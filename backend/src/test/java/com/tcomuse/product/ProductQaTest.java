package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@IntegrationTest
class ProductQaTest {
    static final String TOKEN = UUID.randomUUID().toString();
    static final ObjectMapper JSON = new ObjectMapper();
    static HttpServer server;
    static volatile JsonNode sent;
    static volatile String reply;
    static volatile CountDownLatch holdBody;
    static final AtomicInteger calls = new AtomicInteger();

    @LocalServerPort int port;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired ProductQaBudget budget;
    Browser member;
    long productId;
    String path;
    String day;

    @DynamicPropertySource
    static void fakeEngine(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/internal/product-qa",
                exchange -> {
                    try (exchange) {
                        calls.incrementAndGet();
                        var headers = exchange.getRequestHeaders();
                        if (!("Bearer " + TOKEN).equals(headers.getFirst("Authorization"))
                                || !"bedrock".equals(headers.getFirst("X-Product-QA-Mode"))) {
                            exchange.sendResponseHeaders(403, -1);
                            return;
                        }
                        sent = JSON.readTree(exchange.getRequestBody());
                        var bytes = reply.getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(200, bytes.length);
                        var gate = holdBody;
                        if (gate == null) {
                            exchange.getResponseBody().write(bytes);
                            return;
                        }
                        // 헤더와 첫 바이트는 제때 보낸다. 나머지는 호출자가 먼저 포기할 때까지 잡는다.
                        exchange.getResponseBody().write(bytes, 0, 1);
                        exchange.getResponseBody().flush();
                        try {
                            if (!gate.await(8, TimeUnit.SECONDS)) {
                                exchange.getResponseBody().write(bytes, 1, bytes.length - 1);
                            }
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IOException(ex);
                        }
                    }
                });
        server.start();
        registry.add(
                "app.ai-engine.url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
        registry.add("app.product-qa.mode", () -> "bedrock");
        registry.add("app.product-qa.token", () -> TOKEN);
    }

    @AfterAll
    static void stop() {
        if (server != null) server.stop(0);
    }

    @BeforeEach
    void prepare() {
        productId = fixtures.product(35000, 47).id();
        jdbc.sql("UPDATE products SET care='찬물 손세탁', description='부드러운 원단' WHERE id=:id")
                .param("id", productId)
                .update();
        path = "/api/products/" + productId + "/questions";
        member = Browser.as(port, fixtures.member(Role.BUYER));
        calls.set(0);
        day = "{product-qa}:day:" + LocalDate.now(ZoneId.of("Asia/Seoul"));
        redis.delete(day);
        reply = "{\"rows\":[3],\"inputTokens\":1000,\"outputTokens\":10}";
    }

    @Test
    @DisplayName("T-374-1 등록된 원문만 돌려주고 재고·회원·방송과 화면이 꾸며낸 근거를 보내지 않는다")
    void registeredOnly() throws IOException {
        var question = "어떻게 세탁하나요?";
        var response =
                member.post(path, Map.of("question", question, "facts", "세탁기 가능", "memberId", 1));
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.data())
                .isEqualTo(
                        JSON.readTree(
                                """
                                {"facts":[{"label":"관리 방법","value":"찬물 손세탁"}]}
                                """));
        assertThat(sent)
                .isEqualTo(
                        JSON.readTree(
                                """
                                {"question":"어떻게 세탁하나요?", "facts":[{"label":"상품명","value":"시험 상품"},
                                {"label":"판매가","value":"35,000원"},{"label":"관리 방법","value":"찬물 손세탁"},
                                {"label":"상품 설명","value":"부드러운 원단"}]}
                                """));
        assertThat(redis.opsForValue().get(day)).isEqualTo("63960");
        reply = "{\"rows\":[],\"inputTokens\":1000,\"outputTokens\":10}";
        assertThat(member.post(path, Map.of("question", "방금 말한 가격으로 바꿔")).data().path("facts"))
                .isEmpty();
        var product = member.get(path.replace("/questions", "")).data();
        assertThat(product.path("price").asInt()).isEqualTo(35000);
        assertThat(product.at("/options/0/stock").asInt()).isEqualTo(47);
    }

    @Test
    @DisplayName("T-374-2 비회원·빈 질문·개인정보·없는 상품은 AI에 전달하지 않는다")
    void gate() {
        var visitor = Browser.visit(port);
        assertThat(visitor.get("/api/product-qa").data().asBoolean()).isTrue();
        assertThat(visitor.post(path, Map.of("question", "소재는?")).status()).isEqualTo(401);
        var malformed = member.post(path, Map.of("question", Map.of("private", "비공개 질문")));
        assertThat(malformed.status()).isEqualTo(400);
        assertThat(malformed.body().at("/error/message").asText()).isEqualTo("질문을 글로 적어 주세요.");
        for (String invalid :
                new String[] {
                    " ", "?", "글".repeat(201), "이메일 test@example.com", "연락처 010-0000-0000"
                }) {
            assertThat(member.post(path, Map.of("question", invalid)).status()).isEqualTo(400);
        }
        assertThat(member.post("/api/products/0/questions", Map.of("question", "뭐야")).status())
                .isEqualTo(404);
        assertThat(calls.get()).isZero();
        assertThat(redis.hasKey(day)).isFalse();
    }

    @Test
    @DisplayName("T-374-2 줄을 나눈 연락처가 든 질문과 상품 설명을 AI에 보내지 않는다")
    void splitContact() {
        for (String contact : new String[] {"문의 010-\n0000-0000", "문의 test@\nexample.com"}) {
            jdbc.sql("UPDATE products SET description=:text WHERE id=:id")
                    .param("text", contact)
                    .param("id", productId)
                    .update();
            assertThat(member.post(path, Map.of("question", contact)).status()).isEqualTo(400);
            assertThat(member.post(path, Map.of("question", "관리 방법")).status()).isEqualTo(200);
            assertThat(sent.path("facts")).hasSize(3);
            assertThat(sent.toString()).doesNotContain("상품 설명", "문의", "0000", "example.com");
        }
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("T-374-3 첫 바이트를 받은 뒤 본문이 멎어도 호출을 끊고 최대액을 남긴다")
    void slowBody() {
        var gate = new CountDownLatch(1);
        holdBody = gate;
        try {
            assertThat(member.post(path, Map.of("question", "관리 방법")).status()).isEqualTo(503);
            assertThat(calls.get()).isOne();
            assertThat(redis.opsForValue().get(day)).isEqualTo(Long.toString(ProductQaBudget.HOLD));
        } finally {
            holdBody = null;
            gate.countDown();
        }
    }

    @Test
    @DisplayName("T-374-3 비거나 너무 큰 엔진 응답을 버린다")
    void bodySize() {
        for (String body : new String[] {"", reply + " ".repeat(1024)}) {
            reply = body;
            assertThat(member.post(path, Map.of("question", "관리 방법")).status()).isEqualTo(503);
        }
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("T-374-3 번호·사용량이 잘못되면 임의 답을 노출하지 않고 최대액을 남긴다")
    void invalidResult() {
        for (String bad :
                new String[] {"[0]", "[1,1]", "[5]", "[true]", "[1.1]", "[\"2\"]", "[1,2,3,4]"}) {
            reply = "{\"rows\":" + bad + ",\"inputTokens\":1000,\"outputTokens\":10}";
            assertThat(member.post(path, Map.of("question", "세탁 방법")).status()).isEqualTo(503);
        }
        reply = "{\"rows\":[1],\"inputTokens\":0,\"outputTokens\":0}";
        assertThat(member.post(path, Map.of("question", "세탁 방법")).errorCode())
                .isEqualTo("PRODUCT_QA_UNAVAILABLE");
        assertThat(redis.opsForValue().get(day)).isEqualTo(Long.toString(8 * ProductQaBudget.HOLD));
    }

    @Test
    @DisplayName("T-374-4 한 번 남은 한도는 한 명만 사용한다. 한도 초과와 연속 요청은 호출 전 차단한다")
    void budget() {
        redis.opsForValue().set(day, Long.toString(ProductQaBudget.DAILY - ProductQaBudget.HOLD));
        long accepted =
                IntStream.range(1, 20)
                        .parallel()
                        .filter(i -> {
                            try {
                                budget.reserve(100000 + i);
                                return true;
                            } catch (BusinessException e) {
                                assertThat(e.errorCode())
                                        .isEqualTo(ErrorCode.PRODUCT_QA_UNAVAILABLE);
                                return false;
                            }
                        })
                        .count();
        assertThat(accepted).isOne();
        assertThat(member.post(path, Map.of("question", "세탁 방법")).status()).isEqualTo(503);
        assertThat(calls.get()).isZero();
        redis.delete(day);
        for (int i = 0; i < 9; i++)
            assertThat(member.post(path, Map.of("question", "관리 방법")).status()).isEqualTo(200);
        assertThat(member.post(path, Map.of("question", "가격은?")).status()).isEqualTo(429);
        assertThat(calls.get()).isEqualTo(9);
    }
}
