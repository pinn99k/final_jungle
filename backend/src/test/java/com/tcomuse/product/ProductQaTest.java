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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
    static volatile CountDownLatch selected;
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
                        var started = selected;
                        if (started != null) started.countDown();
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
    @DisplayName("T-374-7 128개 한도 안에서 예전 동일 질문을 찾고 응답 도중 지운 문안은 쓰지 않는다")
    void oldOrWithdrawn() throws Exception {
        String query = "건조기 사용이 가능한가요?";
        long id =
                jdbc.sql(
                                """
                                INSERT INTO product_qas(product_id,question,answer)
                                VALUES (?,?, '건조기도 사용 가능합니다.') RETURNING id
                                """)
                        .param(productId)
                        .param(query)
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO product_qas(product_id,question,answer)
                        SELECT ?, '다른 질문 '||n, '다른 답변' FROM generate_series(1,135) AS n
                        """)
                .param(productId)
                .update();
        reply = "{\"rows\":[5],\"inputTokens\":1600,\"outputTokens\":20}";
        var input = Map.of("question", query);
        assertThat(member.post(path, input).data().at("/facts/0/label").asText()).isEqualTo(query);
        assertThat(sent.path("facts")).hasSize(128);
        var gate = new CountDownLatch(1);
        var seen = new CountDownLatch(1);
        holdBody = gate;
        selected = seen;
        try {
            var pending = CompletableFuture.supplyAsync(() -> member.post(path, input));
            assertThat(seen.await(3, TimeUnit.SECONDS)).isTrue();
            jdbc.sql("DELETE FROM product_qas WHERE id=?").param(id).update();
            gate.countDown();
            assertThat(pending.get(5, TimeUnit.SECONDS).data().path("facts")).isEmpty();
        } finally {
            gate.countDown();
            holdBody = null;
            selected = null;
        }
    }

    @Test
    @DisplayName("T-374-7 원래 문의와 무관하게 판매자가 공개한 같은 상품의 문답만 다음 질문에 반영한다")
    void confirmedOnly() {
        long company =
                jdbc.sql("SELECT company_id FROM products WHERE id=?")
                        .param(productId)
                        .query(Long.class)
                        .single();
        var seller = Browser.as(port, company);
        String inquiries = "/api/products/" + productId + "/inquiries";
        long privateId =
                member.post(
                                inquiries,
                                Map.of(
                                        "question",
                                        "제가 받은 상품을 건조해도 돼요?",
                                        "requestId",
                                        UUID.randomUUID()))
                        .data()
                        .path("id")
                        .asLong();
        long publicId =
                member.post(
                                inquiries,
                                Map.of(
                                        "question",
                                        "선물용 포장도 되나요?",
                                        "isPublic",
                                        true,
                                        "requestId",
                                        UUID.randomUUID()))
                        .data()
                        .path("id")
                        .asLong();
        for (long id : List.of(privateId, publicId)) {
            assertThat(
                            seller.post(
                                            "/api/seller/inquiries/answers",
                                            Map.of(
                                                    "inquiryIds",
                                                    List.of(id),
                                                    "answer",
                                                    "개별 문의에만 보낸 안내입니다."))
                                    .status())
                    .isEqualTo(200);
        }
        var another = fixtures.product(29000, 8);
        jdbc.sql(
                        "INSERT INTO product_qas(product_id,question,answer) VALUES (?, '건조기 사용 방법','다른 상품의 사용 방법')")
                .param(another.id())
                .update();
        var question = Map.of("question", "건조기를 써도 되나요?");
        assertThat(member.post(path, question).status()).isEqualTo(200);
        assertThat(sent.path("facts")).hasSize(4);
        String q = "건조기를 써도 되나요?";
        String a = "건조기는 사용할 수 없습니다.";
        var published =
                seller.post(
                                "/api/seller/inquiries/" + privateId + "/qa",
                                Map.of("question", q, "answer", a, "confirmed", true))
                        .data();
        reply = "{\"rows\":[5],\"inputTokens\":1800,\"outputTokens\":10}";
        var answer = member.post(path, question).data().at("/facts/0");
        assertThat(answer.path("label").asText()).isEqualTo(q);
        assertThat(answer.path("value").asText()).isEqualTo(a);
        assertThat(answer.path("verifiedAt")).isEqualTo(published.path("updatedAt"));
        assertThat(sent.path("facts")).hasSize(5);
        assertThat(sent.at("/facts/4/qaQuestion").asText()).isEqualTo(q);
        assertThat(sent.at("/facts/4/value").asText()).isEqualTo(a);
        assertThat(sent.toString())
                .doesNotContain(
                        "제가 받은",
                        "선물용",
                        "개별 문의",
                        "다른 상품",
                        "memberId",
                        "updatedAt",
                        "verifiedAt",
                        "revision");
        String item = "/api/seller/products/" + productId + "/qas/" + published.path("id").asLong();
        String revised = "건조기는 사용하지 말고 그늘에서 말려 주세요.";
        var edit =
                seller.put(
                        item,
                        Map.of("question", q, "answer", revised, "confirmed", true, "revision", 1));
        assertThat(edit.status()).isEqualTo(200);
        var updated = member.post(path, question).data().at("/facts/0");
        assertThat(updated.path("value").asText()).isEqualTo(revised);
        assertThat(updated.path("verifiedAt")).isEqualTo(edit.data().path("updatedAt"));
        assertThat(seller.delete(item + "?revision=2").status()).isEqualTo(200);
        reply = "{\"rows\":[],\"inputTokens\":1300,\"outputTokens\":6}";
        assertThat(member.post(path, question).data().path("facts")).isEmpty();
        assertThat(sent.path("facts")).hasSize(4);
        assertThat(sent.toString()).doesNotContain(revised);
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
                    " ", "?", "소재\0궁금", "글".repeat(201), "이메일 test@example.com", "연락처 010-0000-0000"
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
