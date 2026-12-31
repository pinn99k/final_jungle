package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.net.InetSocketAddress;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

@IntegrationTest
class ProductScreeningTest {
    private static final String ADMIN = "/api/admin/product-submissions";
    private static final String MINE = "/api/products/mine/submissions";
    private static final byte[] PHOTO = {(byte) 255, (byte) 216, (byte) 255, 0};
    private static final Map<String, String> APPROVE = Map.of("decision", "APPROVE");
    private static final Map<String, String> REJECT =
            Map.of("decision", "REJECT", "reason", "실제 상품의 사진을 올려 주세요.");
    @LocalServerPort int port;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper json;
    @Autowired StringRedisTemplate redis;
    @Autowired ProductImages images;
    Browser company;
    Browser admin;

    @BeforeEach
    void setup() {
        company = Browser.as(port, fixtures.member(Role.COMPANY));
        admin = Browser.as(port, fixtures.member(Role.ADMIN));
    }

    private Browser.Answer send(UUID key, String name) {
        var data =
                Map.of(
                        "name",
                        name,
                        "price",
                        5000,
                        "options",
                        List.of(Map.of("stock", 3)),
                        "details",
                        Map.of(
                                "modelName",
                                "해당 없음",
                                "certification",
                                "해당 없음",
                                "country",
                                "대한민국",
                                "maker",
                                "포근공장",
                                "service",
                                "02-000-0000"));
        return company.postWithFiles(
                key, "/api/products", "product", data, "images", List.of(PHOTO, PHOTO));
    }

    private UUID photo(long id) {
        return jdbc.sql("SELECT photos[1] FROM product_submissions WHERE id=:id")
                .param("id", id)
                .query(UUID.class)
                .single();
    }

    @Test
    @DisplayName("T-403-1 대기 상품은 기업 본인의 신청과 운영자 검수에만 보이며 공개 사진 주소로 열리지 않는다")
    void hidden() {
        var key = UUID.randomUUID();
        var first = send(key, "살아있는 호랑이 분양");
        assertThat(first.status()).isEqualTo(202);
        long id = first.data().path("submissionId").asLong();
        assertThat(send(key, "살아있는 호랑이 분양").data()).isEqualTo(first.data());
        assertThat(send(key, "호랑이 인형").status()).isEqualTo(409);
        assertThat(company.get(MINE).data().path("submissions")).containsExactly(first.data());
        assertThat(company.get("/api/products/mine").data()).isEmpty();
        assertThat(
                        Browser.as(port, fixtures.member(Role.COMPANY))
                                .get(MINE)
                                .data()
                                .path("submissions"))
                .isEmpty();
        var guest = Browser.visit(port);
        String image = ADMIN + "/" + id + "/images/0";
        assertThat(guest.get("/api/products/images/" + photo(id)).status()).isEqualTo(404);
        assertThat(guest.get(image).status()).isEqualTo(401);
        assertThat(company.get(ADMIN).status()).isEqualTo(403);
        assertThat(company.get(image).status()).isEqualTo(403);
        assertThat(admin.get(ADMIN).data().toString()).contains("살아있는 호랑이 분양", "ANIMAL");
        assertThat(admin.get(image).status()).isEqualTo(200);
        assertThat(admin.get(ADMIN + "/" + id + "/images/2").status()).isEqualTo(404);
        assertThat(send(UUID.randomUUID(), "호랑이").status()).isEqualTo(202);
        assertThat(send(UUID.randomUUID(), "호랑이 인형").status()).isEqualTo(201);
        assertThat(send(UUID.randomUUID(), "호랑이 무늬 옷").status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-403-7 기업별 검수 내역은 최신 20건씩 중복 없이 끝까지 읽는다")
    void submissionPages() {
        long oldest = send(UUID.randomUUID(), "호랑이 분양").data().path("submissionId").asLong();
        for (int i = 0; i < 19; i++)
            assertThat(send(UUID.randomUUID(), "호랑이 분양 " + i).status()).isEqualTo(202);
        var twenty = company.get(MINE).data();
        assertThat(twenty.path("submissions")).hasSize(20);
        assertThat(twenty.path("nextBefore").isNull()).isTrue();
        long latest = send(UUID.randomUUID(), "호랑이 분양 20").data().path("submissionId").asLong();
        var first = company.get(MINE).data();
        var results = first.path("submissions");
        assertThat(results).hasSize(20);
        assertThat(results.get(0).path("submissionId").asLong()).isEqualTo(latest);
        long before = first.path("nextBefore").asLong();
        assertThat(before).isEqualTo(results.get(19).path("submissionId").asLong());
        String next = MINE + "?before=" + before;
        assertThat(
                        Browser.as(port, fixtures.member(Role.COMPANY))
                                .get(next)
                                .data()
                                .path("submissions"))
                .isEmpty();
        assertThat(send(UUID.randomUUID(), "호랑이 분양 21").status()).isEqualTo(202);
        var last = company.get(next).data();
        assertThat(last.path("submissions")).hasSize(1);
        assertThat(last.at("/submissions/0/submissionId").asLong()).isEqualTo(oldest);
        assertThat(last.path("nextBefore").isNull()).isTrue();
        assertThat(company.get(MINE + "?before=bad").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-403-2 운영자만 결정한다. 승인하면 공개되고 반려하면 사유만 남기고 사진을 지운다")
    void decision() {
        UUID key = UUID.randomUUID();
        long id = send(key, "호랑이 분양").data().path("submissionId").asLong();
        String path = ADMIN + "/" + id;
        UUID image = photo(id);
        assertThat(company.post(path, APPROVE).status()).isEqualTo(403);
        assertThat(admin.post(path, Map.of("decision", 0)).status()).isEqualTo(400);
        assertThat(admin.post(path, Map.of("decision", "0")).status()).isEqualTo(400);
        assertThat(admin.post(path, Map.of("decision", "REJECT", "reason", " ")).status())
                .isEqualTo(400);
        assertThat(admin.post(path, REJECT).status()).isEqualTo(200);
        assertThat(admin.post(path, APPROVE).status()).isEqualTo(409);
        assertThat(company.get(MINE).data().path("submissions").get(0).path("reason").asText())
                .isEqualTo(REJECT.get("reason"));
        assertThat(send(key, "호랑이 분양").data().path("status").asText()).isEqualTo("REJECTED");
        assertThat(images.find(image)).isEmpty();
        assertThat(company.get("/api/products/mine").data()).isEmpty();
        key = UUID.randomUUID();
        id = send(key, "호랑이 분양").data().path("submissionId").asLong();
        image = photo(id);
        assertThat(admin.post(ADMIN + "/" + id, APPROVE).status()).isEqualTo(200);
        assertThat(admin.get(ADMIN + "/" + id + "/images/0").status()).isEqualTo(404);
        assertThat(company.get("/api/products/mine").data()).hasSize(1);
        assertThat(send(key, "호랑이 분양").data().path("stock").asInt()).isEqualTo(3);
        assertThat(Browser.visit(port).get("/api/products/images/" + image).status())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("T-403-2 두 운영자가 함께 눌러도 한 결정만 반영된다")
    void concurrent() throws Exception {
        var other = Browser.as(port, fixtures.member(Role.ADMIN));
        String path =
                ADMIN
                        + "/"
                        + send(UUID.randomUUID(), "호랑이 분양").data().path("submissionId").asLong();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> admin.post(path, APPROVE).status());
            var two = pool.submit(() -> other.post(path, REJECT).status());
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(200, 409);
            assertThat(company.get("/api/products/mine").data()).hasSize(one.get() == 200 ? 1 : 0);
        }
    }

    @Test
    @DisplayName("T-403-3 열 번째 사진, 잘못된 답과 한도 초과, 운영 기본값을 확인한다")
    void checksEveryBatch() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        var reply = new AtomicReference<>("MISMATCH");
        String token = UUID.randomUUID().toString();
        String key = "product-screening:" + LocalDate.now(ZoneId.of("Asia/Seoul"));
        var input =
                new ProductToAdd(
                        "운동화", 5000, List.of(), null, null, List.of(), List.of(), null, "");
        List<MultipartFile> photos =
                Collections.nCopies(10, new MockMultipartFile("images", PHOTO));
        server.createContext(
                "/internal/product-screening",
                x -> {
                    try (x) {
                        var body = json.readTree(x.getRequestBody());
                        if (body.path("images").size() != 5
                                || !("Bearer " + token)
                                        .equals(x.getRequestHeaders().getFirst("Authorization"))) {
                            x.sendResponseHeaders(403, -1);
                            return;
                        }
                        var verdict = calls.incrementAndGet() == 1 ? "MATCH" : reply.get();
                        if (verdict.equals("TIMEOUT")) {
                            try {
                                Thread.sleep(12000);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                            return;
                        }
                        var bytes =
                                json.writeValueAsBytes(
                                        Map.of(
                                                "verdict",
                                                verdict,
                                                "inputTokens",
                                                1500,
                                                "outputTokens",
                                                3));
                        x.sendResponseHeaders(200, bytes.length);
                        x.getResponseBody().write(bytes);
                    }
                });
        server.start();
        try {
            var env = new MockEnvironment();
            env.setActiveProfiles("prod");
            var url = "http://127.0.0.1:" + server.getAddress().getPort();
            var manual = new ProductScreening(json, redis, env, false, url, token);
            assertThat(manual.evaluate(input, null, photos))
                    .isEqualTo(ProductScreening.Verdict.UNAVAILABLE);
            var auto = new ProductScreening(json, redis, env, true, url, token);
            assertThat(auto.evaluate(input, null, photos))
                    .isEqualTo(ProductScreening.Verdict.MISMATCH);
            assertThat(calls.get()).isEqualTo(2);
            assertThat(redis.opsForValue().get(key))
                    .isEqualTo(Long.toString(2 * ProductScreening.cost(1500, 3)));
            reply.set("UNKNOWN");
            assertThat(auto.evaluate(input, null, photos))
                    .isEqualTo(ProductScreening.Verdict.UNAVAILABLE);
            redis.opsForValue().set(key, "500000");
            assertThat(auto.evaluate(input, null, photos))
                    .isEqualTo(ProductScreening.Verdict.UNAVAILABLE);
            assertThat(calls.get()).isEqualTo(3);
            redis.delete(key);
            reply.set("TIMEOUT");
            assertThat(auto.evaluate(input, null, photos))
                    .isEqualTo(ProductScreening.Verdict.UNAVAILABLE);
            assertThat(calls.get()).isEqualTo(4);
            assertThat(Long.parseLong(redis.opsForValue().get(key))).isPositive();
        } finally {
            redis.delete(key);
            server.stop(0);
        }
    }
}
