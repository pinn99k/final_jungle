package com.tcomuse.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@IntegrationTest
@DirtiesContext
class VoiceTest {
    private static final String token = UUID.randomUUID().toString();
    private static final byte[] pcm = new byte[3200];
    private static final AtomicInteger calls = new AtomicInteger();
    private static final AtomicReference<String> result =
            new AtomicReference<>("{\"draft\":\"찬물 손세탁만 가능합니다.\"}");
    private static HttpServer engine;
    @LocalServerPort int port;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;
    private static final AtomicReference<Runnable> onRequest = new AtomicReference<>();
    @Autowired StringRedisTemplate redis;

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry props) throws IOException {
        engine = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        engine.createContext(
                "/internal/inquiry-voice",
                x -> {
                    try (x) {
                        calls.incrementAndGet();
                        if (!("Bearer " + token)
                                        .equals(x.getRequestHeaders().getFirst("Authorization"))
                                || !"mock".equals(x.getRequestHeaders().getFirst("X-Voice-Mode"))
                                || !Arrays.equals(pcm, x.getRequestBody().readAllBytes())) {
                            x.sendResponseHeaders(403, -1);
                            return;
                        }
                        var callback = onRequest.getAndSet(null);
                        if (callback != null) callback.run();
                        byte[] body = result.get().getBytes(StandardCharsets.UTF_8);
                        x.sendResponseHeaders(200, body.length);
                        x.getResponseBody().write(body);
                    }
                });
        engine.start();
        props.add("app.ai-engine.url", () -> "http://127.0.0.1:" + engine.getAddress().getPort());
        props.add("app.inquiry-voice.mode", () -> "mock");
        props.add("app.inquiry-voice.token", () -> token);
    }

    @AfterAll
    static void shutdown() {
        if (engine != null) engine.stop(0);
    }

    @Test
    @DisplayName("T-486-3 본문이 중간에 멎거나 커져도 시간과 크기 제한을 지킨다")
    void boundedResponse() {
        var release = new CountDownLatch(1);
        engine.createContext(
                "/stall",
                x -> {
                    try (x) {
                        x.sendResponseHeaders(200, 0);
                        x.getResponseBody().write(1);
                        x.getResponseBody().flush();
                        release.await(4, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
        engine.createContext(
                "/large",
                x -> {
                    try (x) {
                        x.sendResponseHeaders(200, 5000);
                        x.getResponseBody().write(new byte[5000]);
                    }
                });
        String base = "http://127.0.0.1:" + engine.getAddress().getPort();
        var stall =
                HttpRequest.newBuilder(URI.create(base + "/stall"))
                        .timeout(Duration.ofMillis(500))
                        .build();
        var large =
                HttpRequest.newBuilder(URI.create(base + "/large"))
                        .timeout(Duration.ofSeconds(3))
                        .build();
        try {
            assertThatThrownBy(() -> VoiceService.receive(stall)).isInstanceOf(IOException.class);
        } finally {
            release.countDown();
        }
        assertThatThrownBy(() -> VoiceService.receive(large)).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("T-486-3 방송 중인 자기 상품의 미답변 라이브 질문만 녹음하고 정리 결과를 자동으로 보내지 않는다")
    void voice() {
        var product = fixtures.product(23000, 10);
        var seller = Browser.as(port, product.companyId());
        var other = Browser.as(port, fixtures.member(Role.COMPANY));
        var buyer = Browser.as(port, fixtures.member(Role.BUYER));
        String base = "/api/seller/inquiries";
        String board = "/api/products/" + product.id() + "/inquiries";
        long broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(60), product).getId();
        String check = base + "/voice?inquiryId=";
        assertThat(seller.get(base + "/voice").data().path("enabled").asBoolean()).isFalse();
        for (boolean visible : List.of(false, true)) {
            long ordinary =
                    buyer.post(
                                    board,
                                    Map.of(
                                            "requestId",
                                            UUID.randomUUID(),
                                            "isPublic",
                                            visible,
                                            "question",
                                            "일반 문의입니다"))
                            .data()
                            .path("id")
                            .asLong();
            assertThat(ordinary).isPositive();
            assertThat(seller.get(check + ordinary).data().path("enabled").asBoolean()).isFalse();
            assertThat(seller.postBytes(base + "/" + ordinary + "/voice", pcm).status())
                    .isEqualTo(404);
        }
        long id =
                buyer.post(
                                board,
                                Map.of(
                                        "broadcastId",
                                        broadcast,
                                        "isPublic",
                                        true,
                                        "question",
                                        "이 옷을 세탁해도 되나요?",
                                        "requestId",
                                        UUID.randomUUID()))
                        .data()
                        .path("id")
                        .asLong();
        String url = base + "/" + id + "/voice";
        String key = "inquiry-voice:mock:" + LocalDate.now(ZoneId.of("Asia/Seoul"));
        assertThat(seller.get(check + id).data().path("enabled").asBoolean()).isTrue();
        assertThat(other.get(check + id).data().path("enabled").asBoolean()).isFalse();
        assertThat(buyer.postBytes(url, pcm).status()).isEqualTo(403);
        assertThat(other.postBytes(url, pcm).status()).isEqualTo(404);
        for (var length : List.of(0, 3, 960001))
            assertThat(seller.postBytes(url, new byte[length]).status()).isEqualTo(400);
        assertThat(calls.get()).isZero();
        assertThat(seller.postBytes(url, pcm).data().path("draft").asText())
                .isEqualTo("찬물 손세탁만 가능합니다.");
        assertThat(redis.opsForHash().get(key, "seconds")).isEqualTo("15");
        assertThat(redis.opsForHash().get(key, "won")).isEqualTo("5");
        assertThat(buyer.get("/api/inquiries/" + id).data().path("answer").isNull()).isTrue();
        long ending = fixtures.liveBroadcast(Instant.now().minusSeconds(60), product).getId();
        long last =
                buyer.post(
                                board,
                                Map.of(
                                        "question",
                                        "두 번째 질문",
                                        "requestId",
                                        UUID.randomUUID(),
                                        "isPublic",
                                        true,
                                        "broadcastId",
                                        ending))
                        .data()
                        .path("id")
                        .asLong();
        String lastUrl = base + "/" + last + "/voice";
        assertThat(seller.get(check + last).data().path("enabled").asBoolean()).isTrue();
        onRequest.set(() ->
                jdbc.sql(
                                "UPDATE broadcasts SET status='ENDED', ended_at=now(), end_reason='HOST' WHERE id=:id")
                        .param("id", ending)
                        .update());
        assertThat(seller.postBytes(lastUrl, pcm).status()).isEqualTo(404);
        assertThat(seller.get(check + last).data().path("enabled").asBoolean()).isFalse();
        assertThat(seller.postBytes(lastUrl, pcm).status()).isEqualTo(404);
        assertThat(calls.get()).isEqualTo(2);
        assertThat(
                        seller.post(
                                        base + "/answers",
                                        Map.of(
                                                "inquiryIds",
                                                List.of(last),
                                                "answer",
                                                "작성한 글로 답해요."))
                                .status())
                .isEqualTo(200);

        result.set("{\"draft\":\"손세탁\",\"raw\":\"원문\"}");
        assertThat(seller.postBytes(url, pcm).status()).isEqualTo(503);
        redis.opsForHash().put(key, "seconds", "1771");
        assertThat(seller.postBytes(url, new byte[960000]).status()).isEqualTo(429);
        redis.opsForHash().put(key, "won", "500");
        assertThat(seller.postBytes(url, pcm).status()).isEqualTo(429);
        assertThat(calls.get()).isEqualTo(3);
        assertThat(
                        seller.post(
                                        base + "/answers",
                                        Map.of(
                                                "inquiryIds",
                                                List.of(id),
                                                "answer",
                                                "차가운 물로 손세탁해 주세요."))
                                .status())
                .isEqualTo(200);
        assertThat(seller.postBytes(url, pcm).status()).isEqualTo(404);
        assertThat(buyer.get("/api/inquiries/" + id).data().path("answer").asText())
                .isEqualTo("차가운 물로 손세탁해 주세요.");
    }
}
