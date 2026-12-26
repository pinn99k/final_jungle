package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class BookingTest {

    private static final Instant TOMORROW =
            Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MINUTES);

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private long companyId;
    private long hostId;
    private Browser company;
    private long knit;
    private long padding;

    @BeforeEach
    void members() {
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        company = Browser.as(port, companyId);
        knit = fixtures.product(companyId, 39_000, 10).id();
        padding = fixtures.product(companyId, 90_000, 5).id();
    }

    @Test
    @DisplayName("T-32 예약하면 기업과 쇼호스트의 내 방송에 나오고, 그 쇼호스트가 켤 수 있다")
    void books() {
        assertThat(ids(company.get("/api/products/mine"))).containsExactly(padding, knit);
        assertThat(ids(company.get("/api/broadcasts/hosts"))).contains(hostId);

        Answer answer = book(company, request());

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.data().path("title").asText()).isEqualTo("겨울 방송");
        assertThat(answer.data().path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(Instant.parse(answer.data().path("scheduledAt").asText())).isEqualTo(TOMORROW);
        long id = answer.data().path("id").asLong();
        assertThat(productsOf(id)).containsExactly(padding, knit);
        Browser host = Browser.as(port, hostId);
        assertThat(ids(company.get("/api/broadcasts/mine"))).containsExactly(id);
        assertThat(ids(host.get("/api/broadcasts/mine"))).containsExactly(id);
        assertThat(host.post("/api/broadcasts/" + id + "/start").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("T-32 상품 없이도, 지금 시각으로도 예약된다")
    void booksNowWithoutProducts() {
        Instant thisMinute = Instant.now().truncatedTo(ChronoUnit.MINUTES);

        Answer answer =
                book(company, with(Map.of("productIds", List.of(), "scheduledAt", thisMinute)));

        // 요청하는 사이에 분이 넘어가면 지난 시각이 되므로 한 번 더 해 본다.
        if (answer.status() == 400) {
            answer =
                    book(
                            company,
                            with(
                                    Map.of(
                                            "productIds",
                                            List.of(),
                                            "scheduledAt",
                                            Instant.now().truncatedTo(ChronoUnit.MINUTES))));
        }
        assertThat(answer.status()).isEqualTo(201);
        assertThat(productsOf(answer.data().path("id").asLong())).isEmpty();
    }

    @Test
    @DisplayName("T-33 쇼호스트에게 같은 시각의 다른 방송이 있으면 예약되지 않는다")
    void hostIsBusy() {
        fixtures.scheduledBroadcast(fixtures.member(Role.COMPANY), hostId, TOMORROW);

        Answer busy = book(company, request());

        assertThat(busy.status()).isEqualTo(409);
        assertThat(busy.errorCode()).isEqualTo("HOST_BUSY");
        assertThat(booked()).isZero();
        assertThat(book(company, with(Map.of("scheduledAt", TOMORROW.plusSeconds(60)))).status())
                .isEqualTo(201);
        assertThat(book(company, with(Map.of("hostId", fixtures.member(Role.SHOWHOST)))).status())
                .isEqualTo(201);
    }

    @Test
    @DisplayName("T-33 예약을 여러 번 한꺼번에 눌러도 방송은 하나만 생긴다")
    void booksOnce() {
        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8)
                        .mapToObj(
                                i -> CompletableFuture.supplyAsync(() -> book(company, request())))
                        .toList();
        List<Integer> statuses = presses.stream().map(press -> press.join().status()).toList();

        assertThat(statuses).containsOnly(201, 409).containsOnlyOnce(201);
        assertThat(booked()).isEqualTo(1);
    }

    @Test
    @DisplayName("T-34 잘못 적은 예약은 까닭과 함께 막힌다")
    void rejectsWrongValues() {
        List<Map<String, Object>> wrong =
                List.of(
                        Map.of("title", "  "),
                        Map.of("title", "가".repeat(101)),
                        Map.of("scheduledAt", Instant.now().minusSeconds(120)),
                        Map.of("scheduledAt", TOMORROW.plus(Duration.ofDays(400))),
                        Map.of("scheduledAt", "내일"),
                        Map.of("productIds", List.of(knit, knit)),
                        Map.of("productIds", LongStream.rangeClosed(1, 51).boxed().toList()));

        for (Map<String, Object> change : wrong) {
            Answer answer = book(company, with(change));
            assertThat(answer.status()).as("%s", change).isEqualTo(400);
            assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        for (String missing : List.of("title", "scheduledAt", "hostId", "productIds")) {
            Map<String, Object> request = request();
            request.remove(missing);
            assertThat(book(company, request).status()).as("%s 없음", missing).isEqualTo(400);
        }
        assertThat(booked()).isZero();
    }

    @Test
    @DisplayName("T-34 남의 상품을 담거나 쇼호스트가 아닌 사람에게 맡길 수 없다")
    void rejectsOthers() {
        long others = fixtures.product(1_000, 1).id();

        assertThat(book(company, with(Map.of("productIds", List.of(knit, others)))).status())
                .isEqualTo(404);
        assertThat(book(company, with(Map.of("hostId", fixtures.member(Role.BUYER)))).status())
                .isEqualTo(404);
        assertThat(booked()).isZero();
        assertThat(ids(company.get("/api/products/mine"))).doesNotContain(others);
    }

    @Test
    @DisplayName("T-34 기업만 예약하고 상품과 쇼호스트 목록을 본다")
    void onlyCompany() {
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(book(other, request()).status()).as("%s", role).isEqualTo(403);
            assertThat(other.get("/api/broadcasts/hosts").status()).isEqualTo(403);
            assertThat(other.get("/api/products/mine").status()).isEqualTo(403);
        }
        Browser visitor = Browser.visit(port);
        assertThat(book(visitor, request()).status()).isEqualTo(401);
        assertThat(visitor.get("/api/broadcasts/hosts").status()).isEqualTo(401);
        assertThat(visitor.get("/api/products/mine").status()).isEqualTo(401);
        assertThat(booked()).isZero();
    }

    /** 내일, 패딩 다음에 니트를 소개하는 예약. */
    private Map<String, Object> request() {
        Map<String, Object> request = new HashMap<>();
        request.put("title", "겨울 방송");
        request.put("scheduledAt", TOMORROW.toString());
        request.put("hostId", hostId);
        request.put("productIds", List.of(padding, knit));
        return request;
    }

    private Map<String, Object> with(Map<String, Object> change) {
        Map<String, Object> request = request();
        change.forEach((name, value) ->
                request.put(name, value instanceof Instant at ? at.toString() : value));
        return request;
    }

    private static Answer book(Browser who, Map<String, Object> request) {
        return who.post("/api/broadcasts", request);
    }

    private long booked() {
        return jdbc.sql("SELECT count(*) FROM broadcasts WHERE company_id = :company")
                .param("company", companyId)
                .query(Long.class)
                .single();
    }

    private List<Long> productsOf(long broadcastId) {
        return jdbc.sql(
                        """
                        SELECT product_id FROM broadcast_products
                        WHERE broadcast_id = :id ORDER BY position
                        """)
                .param("id", broadcastId)
                .query(Long.class)
                .list();
    }

    private static List<Long> ids(Answer answer) {
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .map((JsonNode each) -> each.path("id").asLong())
                .toList();
    }
}
