package com.tcomuse.inquiry;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

@Service
class VoiceService {
    private static final Logger log = LoggerFactory.getLogger(VoiceService.class);
    private static final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final int BYTES_PER_SECOND = 32000;
    private static final int MAX_BYTES = 30 * BYTES_PER_SECOND;
    // 음성 시간과 요약 추정액을 함께 예약한다. 결과가 유실돼도 이중으로 쓰지 않는다.
    private static final RedisScript<Long> RESERVE =
            RedisScript.of(
                    """
                    local seconds=tonumber(redis.call('HGET', KEYS[1], 'seconds') or 0)
                    local won=tonumber(redis.call('HGET', KEYS[1], 'won') or 0)
                    if seconds+tonumber(ARGV[1])>1800 or won+5>500 then return 0 end
                    redis.call('HINCRBY',KEYS[1],'seconds',ARGV[1])
                    redis.call('HINCRBY',KEYS[1],'won',5)
                    redis.call('EXPIRE',KEYS[1],172800)
                    return 1
                    """,
                    Long.class);

    private final InquiryStore store;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final String mode, url, token;

    VoiceService(
            InquiryStore store,
            StringRedisTemplate redis,
            ObjectMapper json,
            @Value("${app.inquiry-voice.mode:off}") String mode,
            @Value("${app.ai-engine.url:}") String url,
            @Value("${app.inquiry-voice.token:}") String token) {
        this.store = store;
        this.redis = redis;
        this.json = json;
        this.mode = mode;
        this.url = url;
        this.token = token;
    }

    private boolean enabled() {
        return ("mock".equals(mode) || "aws".equals(mode))
                && !url.isBlank()
                && token.matches("[!-~]{32,}");
    }

    boolean available(long company, long inquiry) {
        return enabled() && store.canRecord(company, inquiry);
    }

    private void requireLive(long company, long inquiry) {
        if (!store.canRecord(company, inquiry)) throw new BusinessException(ErrorCode.NOT_FOUND);
    }

    String draft(long company, long inquiry, InputStream input) {
        if (!enabled()) throw new BusinessException(ErrorCode.INQUIRY_VOICE_UNAVAILABLE);
        requireLive(company, inquiry);
        try {
            // 파일 업로드를 거치지 않고, 길이를 알 수 없는 요청도 상한까지만 읽는다.
            byte[] pcm = input.readNBytes(MAX_BYTES + 1);
            if (pcm.length == 0
                    || pcm.length > MAX_BYTES
                    || pcm.length % (BYTES_PER_SECOND / 10) != 0)
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "30초 안으로 다시 녹음해 주세요.");
            requireLive(company, inquiry);
            reserve(Math.max(15, Math.ceilDiv(pcm.length, BYTES_PER_SECOND)));
            var request =
                    HttpRequest.newBuilder(
                                    URI.create(
                                            url.replaceFirst("/+$", "")
                                                    + "/internal/inquiry-voice"))
                            .timeout(Duration.ofSeconds(43))
                            .header("Authorization", "Bearer " + token)
                            .header("X-Voice-Mode", mode)
                            .header("Content-Type", "application/octet-stream")
                            .POST(HttpRequest.BodyPublishers.ofByteArray(pcm))
                            .build();
            var root =
                    json.reader()
                            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                            .readTree(receive(request));
            // 응답을 기다리는 사이에 방송이 끝났거나 다른 창에서 먼저 답했다면 초안을 폐기한다.
            requireLive(company, inquiry);
            if (root != null && root.size() == 1 && root.path("draft").isTextual()) {
                String text = root.path("draft").textValue();
                if (text.length() <= 500) return InquiryText.checked(text);
            }
            log.warn("판매자 음성 초안 응답 형식 오류");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException | DataAccessException e) {
            log.warn("판매자 음성 초안 중단. 종류 {}", e.getClass().getSimpleName());
        }
        throw new BusinessException(ErrorCode.INQUIRY_VOICE_UNAVAILABLE);
    }

    // 헤더를 받고 본문이 지연되어도 전체 호출 시간을 넘기지 않는다.
    static byte[] receive(HttpRequest request) throws IOException, InterruptedException {
        var bytes = new ByteArrayOutputStream();
        var collector =
                HttpResponse.BodyHandlers.ofByteArrayConsumer(part ->
                        part.ifPresent(chunk -> {
                            if (chunk.length > 4096 - bytes.size())
                                throw new IllegalArgumentException();
                            bytes.writeBytes(chunk);
                        }));
        var pending = http.sendAsync(request, collector);
        try {
            var response =
                    pending.get(request.timeout().orElseThrow().toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) throw new IOException();
            return bytes.toByteArray();
        } catch (ExecutionException | CancellationException | TimeoutException e) {
            throw new IOException(e);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    private void reserve(int seconds) {
        var day = LocalDate.now(ZoneId.of("Asia/Seoul"));
        String key = "inquiry-voice:" + mode + ":" + day;
        Long ok = redis.execute(RESERVE, List.of(key), Integer.toString(seconds));
        if (Long.valueOf(0).equals(ok))
            throw new BusinessException(
                    ErrorCode.TOO_MANY_ATTEMPTS, "오늘의 음성 답변 한도를 다 썼어요. 답변을 직접 입력해 주세요.");
        if (!Long.valueOf(1).equals(ok))
            throw new BusinessException(ErrorCode.INQUIRY_VOICE_UNAVAILABLE);
    }
}
