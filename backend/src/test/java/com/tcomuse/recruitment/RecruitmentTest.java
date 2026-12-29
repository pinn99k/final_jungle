package com.tcomuse.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
class RecruitmentTest {

    private static final String PATH = "/api/recruitments";
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private final LocalDate today = LocalDate.now(KOREA);
    private long companyId;
    private Browser company;
    private Browser host;
    private long knit;
    private long padding;

    @BeforeEach
    void members() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        host = Browser.as(port, fixtures.member(Role.SHOWHOST));
        knit = fixtures.product(companyId, 39_000, 10).id();
        padding = fixtures.product(companyId, 90_000, 5).id();
    }

    @Test
    @DisplayName("T-306-1 올린 글이 적은 그대로 기업과 쇼호스트에게 보인다")
    void posts() {
        Answer answer = post(company, with(Map.of("description", "  직접 입어 보며 차분하게\n")));

        assertThat(answer.status()).isEqualTo(201);
        JsonNode posted = answer.data();
        assertThat(posted.path("companyNickname").asText())
                .isEqualTo(Fixtures.nicknameOf(companyId));
        assertThat(posted.path("broadcastOn").asText()).isEqualTo(today.plusDays(10).toString());
        assertThat(posted.path("pay").asInt()).isEqualTo(300_000);
        assertThat(posted.path("description").asText()).isEqualTo("직접 입어 보며 차분하게");
        assertThat(Instant.parse(posted.path("applyUntil").asText())).isEqualTo(deadline());
        assertThat(posted.path("open").asBoolean()).isTrue();
        assertThat(ids(posted.path("products"))).containsExactly(padding, knit);
        assertThat(posted.at("/products/0/price").asInt()).isEqualTo(90_000);

        assertThat(company.get(PATH + "/mine").data().get(0)).isEqualTo(posted);
        assertThat(host.get(PATH).data().path("recruitments").get(0)).isEqualTo(posted);
        String one = PATH + "/" + posted.path("id").asLong();
        assertThat(company.get(one).data()).isEqualTo(posted);
        assertThat(host.get(one).data()).isEqualTo(posted);
    }

    @Test
    @DisplayName("T-306-1 최근 글부터 30개씩, 이어서 읽어도 겹치거나 빠지지 않는다")
    void pages() {
        List<Long> posted =
                IntStream.range(0, 32).mapToObj(i -> idOf(post(company, request()))).toList();

        JsonNode first = host.get(PATH).data();
        JsonNode second = host.get(PATH + "?before=" + first.path("nextBefore").asLong()).data();

        assertThat(first.path("recruitments")).hasSize(30);
        List<Long> read = new ArrayList<>(ids(first.path("recruitments")));
        read.addAll(ids(second.path("recruitments")));
        assertThat(read.subList(0, 32)).containsExactlyElementsOf(posted.reversed());
        assertThat(ids(company.get(PATH + "/mine").data()))
                .containsExactlyElementsOf(posted.reversed());
        assertThat(host.get(PATH + "?before=1").data().path("nextBefore").isNull()).isTrue();
        assertThat(host.get(PATH + "?before=abc").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-306-2 여러 번 한꺼번에 눌러도 글은 하나이고 같은 답이 온다")
    void postsOnce() {
        UUID requestId = UUID.randomUUID();

        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8)
                        .mapToObj(i ->
                                CompletableFuture.supplyAsync(
                                        () -> company.post(requestId, PATH, request())))
                        .toList();
        List<Answer> answers = presses.stream().map(CompletableFuture::join).toList();

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        assertThat(answers.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(posted(companyId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-306-2 마감된 뒤 다시 보내도 처음 글을 주고, 내용을 바꾸면 막는다")
    void sameRequest() {
        UUID requestId = UUID.randomUUID();
        long id = idOf(company.post(requestId, PATH, request()));
        company.post(PATH + "/" + id + "/close");

        Answer again = company.post(requestId, PATH, request());

        assertThat(again.status()).isEqualTo(201);
        assertThat(idOf(again)).isEqualTo(id);
        assertThat(again.data().path("open").asBoolean()).isFalse();
        List<Map<String, Object>> changes =
                List.of(
                        Map.of("productIds", List.of(knit, padding)),
                        Map.of("broadcastOn", today.plusDays(11).toString()),
                        Map.of("pay", 300_001),
                        Map.of("description", "신나게"),
                        Map.of("applyUntil", deadline().plusSeconds(60).toString()));
        for (Map<String, Object> change : changes) {
            Answer changed = company.post(requestId, PATH, with(change));
            assertThat(changed.status()).as("%s", change).isEqualTo(409);
            assertThat(changed.errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        }
        assertThat(posted(companyId)).isEqualTo(1);

        expire(id);
        String passed = company.get(PATH + "/" + id).data().path("applyUntil").asText();
        Answer late = company.post(requestId, PATH, with(Map.of("applyUntil", passed)));
        assertThat(late.status()).as("마감 시각이 지난 뒤 다시 온 요청").isEqualTo(201);
        assertThat(idOf(late)).isEqualTo(id);

        long otherId = fixtures.member(Role.COMPANY);
        long othersProduct = fixtures.product(otherId, 1_000, 1).id();
        Answer others =
                Browser.as(port, otherId)
                        .post(requestId, PATH, with(Map.of("productIds", List.of(othersProduct))));
        assertThat(others.status()).as("다른 기업이 쓴 같은 번호").isEqualTo(201);
        assertThat(idOf(others)).isNotEqualTo(id);
    }

    @Test
    @DisplayName("T-306-3 잘못 적은 글은 까닭과 함께 막힌다")
    void rejectsWrongValues() {
        List<Map<String, Object>> wrong =
                List.of(
                        Map.of("productIds", List.of()),
                        Map.of("productIds", List.of(knit, knit)),
                        Map.of("productIds", LongStream.rangeClosed(1, 51).boxed().toList()),
                        Map.of("pay", 0),
                        Map.of("pay", 100_000_001),
                        Map.of("description", "  "),
                        Map.of("description", "가".repeat(1001)),
                        Map.of("description", "차분\0하게"),
                        Map.of("broadcastOn", today.minusDays(1).toString()),
                        Map.of("broadcastOn", today.plusYears(1).plusDays(1).toString()),
                        Map.of("broadcastOn", "내일"),
                        Map.of("applyUntil", Instant.now().minusSeconds(3600).toString()),
                        Map.of("applyUntil", endOf(today.plusDays(10)).toString()));

        for (Map<String, Object> change : wrong) {
            Answer answer = post(company, with(change));
            assertThat(answer.status()).as("%s", change).isEqualTo(400);
            assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        for (String missing : request().keySet()) {
            Map<String, Object> request = request();
            request.remove(missing);
            assertThat(post(company, request).status()).as("%s 없음", missing).isEqualTo(400);
        }
        assertThat(company.post(PATH, request()).status()).as("요청 번호 없음").isEqualTo(400);
        long others = fixtures.product(1_000, 1).id();
        assertThat(post(company, with(Map.of("productIds", List.of(knit, others)))).status())
                .as("남의 상품")
                .isEqualTo(404);
        assertThat(posted(companyId)).isZero();
    }

    @Test
    @DisplayName("T-306-3 범위의 끝까지는 올라간다")
    void acceptsEdges() {
        Map<String, Object> smallest =
                with(
                        Map.of(
                                "broadcastOn",
                                today.toString(),
                                "applyUntil",
                                endOf(today).minusMillis(1).toString(),
                                "pay",
                                1,
                                "description",
                                "가".repeat(1000)));

        assertThat(post(company, smallest).status()).isEqualTo(201);
        assertThat(
                        post(
                                        company,
                                        with(
                                                Map.of(
                                                        "broadcastOn",
                                                        today.plusYears(1).toString(),
                                                        "pay",
                                                        100_000_000)))
                                .status())
                .isEqualTo(201);
    }

    @Test
    @DisplayName("T-306-4 직접 마감하거나 시각이 지나면 쇼호스트의 목록에서 빠진다")
    void closes() {
        long closed = idOf(post(company, request()));
        long expired = idOf(post(company, request()));
        long open = idOf(post(company, request()));

        Answer answer = company.post(PATH + "/" + closed + "/close");
        Object closedAt = closedAt(closed);
        Answer again = company.post(PATH + "/" + closed + "/close");
        expire(expired);
        Answer late = company.post(PATH + "/" + expired + "/close");

        for (Answer each : List.of(answer, again, late)) {
            assertThat(each.status()).isEqualTo(200);
            assertThat(each.data().path("open").asBoolean()).isFalse();
        }
        assertThat(closedAt).isNotNull();
        assertThat(closedAt(closed)).as("처음 마감한 때").isEqualTo(closedAt);
        assertThat(closedAt(expired)).as("시각이 지나 마감된 글").isNull();
        assertThat(ids(host.get(PATH).data().path("recruitments")))
                .contains(open)
                .doesNotContain(closed, expired);
        JsonNode mine = company.get(PATH + "/mine").data();
        assertThat(ids(mine)).containsExactly(open, expired, closed);
        assertThat(mine)
                .extracting(each -> each.path("open").asBoolean())
                .containsExactly(true, false, false);
        assertThat(host.get(PATH + "/" + closed).data().path("open").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("T-306-5 다른 기업은 남의 모집 글을 보거나 마감할 수 없다")
    void hidesFromOtherCompany() {
        long id = idOf(post(company, request()));
        Browser other = Browser.as(port, fixtures.member(Role.COMPANY));

        assertThat(other.get(PATH + "/" + id).status()).isEqualTo(404);
        assertThat(other.post(PATH + "/" + id + "/close").status()).isEqualTo(404);
        assertThat(ids(other.get(PATH + "/mine").data())).isEmpty();
        assertThat(closedAt(id)).isNull();
        assertThat(company.get(PATH + "/" + Long.MAX_VALUE).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-306-5 역할마다 부를 수 있는 것이 다르다")
    void rolesOnly() {
        long id = idOf(post(company, request()));
        String one = PATH + "/" + id;

        assertThat(company.get(PATH).status()).as("기업의 쇼호스트 목록").isEqualTo(403);
        assertThat(host.get(PATH + "/mine").status()).isEqualTo(403);
        assertThat(post(host, request()).status()).isEqualTo(403);
        assertThat(host.post(one + "/close").status()).isEqualTo(403);
        Map<Browser, Integer> outsiders =
                Map.of(
                        Browser.as(port, fixtures.member(Role.BUYER)), 403,
                        Browser.as(port, fixtures.member(Role.ADMIN)), 403,
                        Browser.visit(port), 401);
        outsiders.forEach((outsider, status) -> {
            assertThat(outsider.get(PATH).status()).isEqualTo(status);
            assertThat(outsider.get(PATH + "/mine").status()).isEqualTo(status);
            assertThat(outsider.get(one).status()).isEqualTo(status);
            assertThat(post(outsider, request()).status()).isEqualTo(status);
            assertThat(outsider.post(one + "/close").status()).isEqualTo(status);
        });
        assertThat(closedAt(id)).isNull();
        assertThat(posted(companyId)).isEqualTo(1);
    }

    /** 패딩 다음에 니트를 소개할, 열흘 뒤의 방송. */
    private Map<String, Object> request() {
        Map<String, Object> request = new HashMap<>();
        request.put("productIds", List.of(padding, knit));
        request.put("broadcastOn", today.plusDays(10).toString());
        request.put("pay", 300_000);
        request.put("description", "직접 입어 보며 차분하게");
        request.put("applyUntil", deadline().toString());
        return request;
    }

    private Map<String, Object> with(Map<String, Object> change) {
        Map<String, Object> request = request();
        request.putAll(change);
        return request;
    }

    /** 방송 이레 전 자정. */
    private Instant deadline() {
        return endOf(today.plusDays(2));
    }

    private static Instant endOf(LocalDate day) {
        return day.plusDays(1).atStartOfDay(KOREA).toInstant();
    }

    private static Answer post(Browser who, Map<String, Object> request) {
        return who.post(UUID.randomUUID(), PATH, request);
    }

    /** 마감 시각이 한 시간 전에 지난 것으로 바꾼다. */
    private void expire(long id) {
        jdbc.sql(
                        """
                        UPDATE recruitments
                        SET apply_until = date_trunc('second', now()) - interval '1 hour'
                        WHERE id = :id
                        """)
                .param("id", id)
                .update();
    }

    private Object closedAt(long id) {
        return jdbc.sql("SELECT closed_at FROM recruitments WHERE id = :id")
                .param("id", id)
                .query()
                .singleRow()
                .get("closed_at");
    }

    private long posted(long companyId) {
        return jdbc.sql("SELECT count(*) FROM recruitments WHERE company_id = :company")
                .param("company", companyId)
                .query(Long.class)
                .single();
    }

    private static long idOf(Answer answer) {
        return answer.data().path("id").asLong();
    }

    private static List<Long> ids(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }
}
