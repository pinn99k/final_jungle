package com.tcomuse.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class ProductScreening {
    enum Verdict {
        MATCH,
        MISMATCH,
        ANIMAL,
        PROHIBITED,
        RESTRICTED,
        QUALITY,
        UNCERTAIN,
        UNAVAILABLE
    }

    private static final Logger log = LoggerFactory.getLogger(ProductScreening.class);
    private static final int GROUP = 5;
    private final ObjectMapper json;
    private final StringRedisTemplate redis;
    private final boolean mock;
    private final boolean enabled;
    private final String url;
    private final String token;
    private final HttpClient http =
            HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(2))
                    .build();

    ProductScreening(
            ObjectMapper json,
            StringRedisTemplate redis,
            Environment environment,
            @Value("${app.product-screening.enabled:false}") boolean enabled,
            @Value("${app.ai-engine.url:}") String url,
            @Value("${app.product-screening.token:}") String token) {
        this.json = json;
        this.redis = redis;
        this.mock = environment.acceptsProfiles(Profiles.of("local & !prod"));
        this.enabled = enabled;
        this.url = url.strip().replaceAll("/+$", "");
        this.token = token;
    }

    Verdict evaluate(
            ProductToAdd product,
            String kind,
            List<MultipartFile> photos,
            boolean automaticApproval) {
        var hold = ProductPolicy.hold(product);
        if (hold.isPresent()) return hold.get();
        if (kind == null || !automaticApproval) return Verdict.RESTRICTED;
        // 로컬은 같은 판매 기준을 적용하되 실제 사진 판독과 과금만 생략한다.
        if (mock) return Verdict.MATCH;
        if (!enabled || url.isBlank() || !token.matches("[!-~]{32,}")) return Verdict.UNAVAILABLE;
        try {
            for (int i = 0; i < photos.size(); i += GROUP) {
                var part = photos.subList(i, Math.min(photos.size(), i + GROUP));
                Verdict verdict = inspect(product, kind, part, i);
                if (verdict != Verdict.MATCH) return verdict;
            }
            return Verdict.MATCH;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("상품 검수 중단, 운영자 확인 필요");
        } catch (IOException | RuntimeException e) {
            log.warn("상품 검수 불가, 운영자 확인 필요: {}", e.getClass().getSimpleName());
        }
        return Verdict.UNAVAILABLE;
    }

    // 1/1000원 단위로 합산한다. 한도 확인과 예약 사이에 다른 서버가 끼어들 수 없다.
    private static final RedisScript<Long> RESERVE =
            RedisScript.of(
                    """
                    local used = tonumber(redis.call('GET', KEYS[1]) or 0)
                    if used + tonumber(ARGV[1]) > 500000 then return 0 end
                    redis.call('INCRBY', KEYS[1], ARGV[1])
                    redis.call('EXPIRE', KEYS[1], 172800)
                    return 1
                    """,
                    Long.class);

    static long cost(int inputs, int outputs) {
        return (inputs * 792L + outputs * 6512L + 999) / 1000;
    }

    private Verdict inspect(
            ProductToAdd p, String kind, List<MultipartFile> photos, int firstImageIndex)
            throws IOException, InterruptedException {
        var data = json.createObjectNode();
        data.put("name", p.name()).put("kind", kind).put("description", p.description());
        data.put("firstImageIndex", firstImageIndex);
        // 글의 UTF-8 바이트 수에 지시문과 형식 여유분을 더한다. 실패 시 예약액을 남긴다.
        int maxInputs = json.writeValueAsBytes(data).length + 4096 + 230 * photos.size();
        long reserved = cost(maxInputs, 32);
        var images = data.putArray("images");
        for (var photo : photos) images.add(photo.getBytes());
        var request =
                HttpRequest.newBuilder(URI.create(url + "/internal/product-screening"))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(11))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(data)))
                        .build();
        String key = "product-screening:" + LocalDate.now(ZoneId.of("Asia/Seoul"));
        if (!Long.valueOf(1).equals(redis.execute(RESERVE, List.of(key), Long.toString(reserved))))
            return Verdict.UNAVAILABLE;
        var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > 1024)
            return Verdict.UNAVAILABLE;
        var answer =
                json.reader()
                        .with(
                                com.fasterxml.jackson.databind.DeserializationFeature
                                        .FAIL_ON_TRAILING_TOKENS)
                        .readTree(response.body());
        var in = answer.path("inputTokens");
        var out = answer.path("outputTokens");
        if (answer.size() != 3
                || !in.isInt()
                || !out.isInt()
                || in.intValue() < 1
                || in.intValue() > maxInputs
                || out.intValue() < 1
                || out.intValue() > 32) return Verdict.UNAVAILABLE;
        Verdict verdict = Verdict.valueOf(answer.path("verdict").asText());
        long refund = reserved - cost(in.intValue(), out.intValue());
        if (refund > 0) redis.execute(REFUND, List.of(key), Long.toString(refund));
        return verdict;
    }

    private static final RedisScript<Long> REFUND =
            RedisScript.of(
                    """
                    local used = tonumber(redis.call('GET', KEYS[1]) or 0)
                    if used < tonumber(ARGV[1]) then return 0 end
                    return redis.call('DECRBY',KEYS[1],ARGV[1])
                    """,
                    Long.class);
}
