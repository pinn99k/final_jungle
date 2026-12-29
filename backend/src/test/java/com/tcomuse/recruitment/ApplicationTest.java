package com.tcomuse.recruitment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class ApplicationTest {

    private static final String PATH = "/api/recruitments";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private PlatformTransactionManager transactions;

    private Browser company;
    private long hostId;
    private Browser host;
    private long otherHostId;
    private Browser otherHost;
    private long product;
    private long id;

    @BeforeEach
    void recruitment() {
        long companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        product = fixtures.product(companyId, 39_000, 10).id();
        hostId = fixtures.member(Role.SHOWHOST);
        host = Browser.as(port, hostId);
        otherHostId = fixtures.member(Role.SHOWHOST);
        otherHost = Browser.as(port, otherHostId);
        id = post();
    }

    @Test
    @DisplayName("T-309-1 지원한 순서대로 닉네임, 한마디, 시각만 기업에 보인다")
    void showsApplicantsToCompany() {
        Answer applied = apply(host, "  겨울옷 방송을 해 봤어요\n");
        apply(otherHost, "  ");

        assertThat(applied.status()).isEqualTo(201);
        assertThat(applied.data().at("/application/message").asText()).isEqualTo("겨울옷 방송을 해 봤어요");
        JsonNode applicants = company.get(applications()).data();
        assertThat(applicants).hasSize(2);
        JsonNode first = applicants.get(0);
        assertThat(first.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder("showhostId", "nickname", "message", "appliedAt");
        assertThat(first.path("showhostId").asLong()).isEqualTo(hostId);
        assertThat(first.path("nickname").asText()).isEqualTo(Fixtures.nicknameOf(hostId));
        assertThat(first.path("message").asText()).isEqualTo("겨울옷 방송을 해 봤어요");
        assertThat(first.path("appliedAt")).isEqualTo(applied.data().at("/application/appliedAt"));
        assertThat(applicants.get(1).path("showhostId").asLong()).isEqualTo(otherHostId);
        assertThat(applicants.get(1).path("message").isNull()).as("적지 않은 한마디").isTrue();
    }

    @Test
    @DisplayName("T-309-1 지원한 글은 최근에 지원한 것부터 나오고, 마감돼도 남는다")
    void listsApplied() {
        long later = post();
        long notApplied = post();
        apply(host, "둘째");
        Answer first = host.post(PATH + "/" + later + "/applications", Map.of("message", "셋째"));
        company.post(PATH + "/" + id + "/close");

        JsonNode applied = host.get(PATH + "/applied").data();

        assertThat(ids(applied)).containsExactly(later, id);
        assertThat(applied.get(0)).isEqualTo(first.data());
        assertThat(applied.get(1).path("open").asBoolean()).isFalse();
        assertThat(applied.get(1).at("/application/message").asText()).isEqualTo("둘째");
        JsonNode open = host.get(PATH).data().path("recruitments");
        assertThat(ids(open)).contains(later, notApplied).doesNotContain(id);
        for (JsonNode each : open) {
            assertThat(each.path("application").isNull())
                    .as("모집 중 목록의 지원함 표시")
                    .isEqualTo(each.path("id").asLong() != later);
        }
    }

    @Test
    @DisplayName("T-309-1 한마디는 500자까지 받고 저장할 수 없는 글자는 막는다")
    void limitsMessage() {
        for (String wrong : List.of("가".repeat(501), "안녕\0하세요")) {
            Answer answer = apply(host, wrong);
            assertThat(answer.status()).isEqualTo(400);
            assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(count(id)).isZero();

        assertThat(apply(host, "가".repeat(500)).status()).isEqualTo(201);
        assertThat(otherHost.post(applications(), Map.of()).status()).as("한마디 없음").isEqualTo(201);
    }

    @Test
    @DisplayName("T-309-2 여러 번 한꺼번에 눌러도 지원은 하나이고 같은 답이 온다")
    void appliesOnce() {
        List<CompletableFuture<Answer>> presses =
                IntStream.range(0, 8)
                        .mapToObj(i -> CompletableFuture.supplyAsync(() -> apply(host, "해 볼게요")))
                        .toList();
        List<Answer> answers = presses.stream().map(CompletableFuture::join).toList();

        assertThat(answers).extracting(Answer::status).containsOnly(201);
        assertThat(answers.stream().map(Answer::data).distinct()).hasSize(1);
        assertThat(count(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-309-2 마감된 뒤 다시 보내도 처음 지원을 주고, 다른 한마디는 막는다")
    void sameApplication() {
        JsonNode first = apply(host, "해 볼게요").data().path("application");

        Answer changed = apply(host, "마음이 바뀌었어요");
        company.post(PATH + "/" + id + "/close");
        Answer again = apply(host, "해 볼게요");

        assertThat(changed.status()).isEqualTo(409);
        assertThat(changed.errorCode()).isEqualTo("ALREADY_APPLIED");
        assertThat(again.status()).isEqualTo(201);
        assertThat(again.data().path("open").asBoolean()).isFalse();
        assertThat(again.data().path("application")).isEqualTo(first);
        assertThat(count(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-309-3 직접 마감했거나 시각이 지난 글에는 지원할 수 없다")
    void rejectsClosed() {
        long expired = post();
        company.post(PATH + "/" + id + "/close");
        jdbc.sql("UPDATE recruitments SET apply_until = now() - interval '1 hour' WHERE id = :id")
                .param("id", expired)
                .update();

        for (long closed : List.of(id, expired)) {
            Answer answer = host.post(PATH + "/" + closed + "/applications", Map.of());
            assertThat(answer.status()).isEqualTo(409);
            assertThat(answer.errorCode()).isEqualTo("RECRUITMENT_CLOSED");
            assertThat(count(closed)).isZero();
        }
        assertThat(host.post(PATH + "/" + Long.MAX_VALUE + "/applications", Map.of()).status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("T-309-3 마감이 저장되는 도중에 온 지원은 기다렸다가 막힌다")
    void waitsForClosing() {
        CompletableFuture<Answer> late =
                new TransactionTemplate(transactions)
                        .execute(closing -> {
                            jdbc.sql("UPDATE recruitments SET closed_at = now() WHERE id = :id")
                                    .param("id", id)
                                    .update();
                            CompletableFuture<Answer> applying =
                                    CompletableFuture.supplyAsync(() -> apply(host, "늦었나요"));
                            awaitBlocked(1);
                            return applying;
                        });

        assertThat(late.join().errorCode()).isEqualTo("RECRUITMENT_CLOSED");
        assertThat(count(id)).isZero();
    }

    @Test
    @DisplayName("T-309-3 지원이 저장되는 도중에 누른 마감은 기다렸다가 답한다")
    void closingWaitsForApplication() {
        List<CompletableFuture<Answer>> both =
                new TransactionTemplate(transactions)
                        .execute(holding -> {
                            // 같은 지원을 먼저 넣어 두면 서버의 지원이 글을 잠근 채 저장하는 데서 멈춘다.
                            jdbc.sql(
                                            "INSERT INTO recruitment_applications VALUES (:id, :host, NULL, now())")
                                    .param("id", id)
                                    .param("host", hostId)
                                    .update();
                            CompletableFuture<Answer> applying =
                                    CompletableFuture.supplyAsync(() -> apply(host, "해 볼게요"));
                            awaitBlocked(1);
                            CompletableFuture<Answer> closing =
                                    CompletableFuture.supplyAsync(
                                            () -> company.post(PATH + "/" + id + "/close"));
                            awaitBlocked(2);
                            holding.setRollbackOnly();
                            return List.of(applying, closing);
                        });

        assertThat(both.get(0).join().status()).isEqualTo(201);
        assertThat(both.get(1).join().data().path("open").asBoolean()).isFalse();
        assertThat(count(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("T-309-4 다른 사람의 지원은 보이지 않고, 역할마다 부를 수 있는 것이 다르다")
    void hidesFromOthers() {
        apply(host, "해 볼게요");
        String one = PATH + "/" + id;

        assertThat(otherHost.get(one).data().path("application").isNull()).isTrue();
        assertThat(otherHost.get(PATH).data().toString()).doesNotContain("해 볼게요");
        assertThat(otherHost.get(PATH + "/applied").data()).isEmpty();
        assertThat(host.get(applications()).status()).as("쇼호스트가 보는 지원자").isEqualTo(403);
        assertThat(company.get(one).data().path("application").isNull()).isTrue();
        assertThat(company.get(PATH + "/applied").status()).isEqualTo(403);
        assertThat(apply(company, "제가 할게요").status()).isEqualTo(403);

        Browser otherCompany = Browser.as(port, fixtures.member(Role.COMPANY));
        assertThat(otherCompany.get(applications()).status()).isEqualTo(404);
        Map<Browser, Integer> outsiders =
                Map.of(
                        Browser.as(port, fixtures.member(Role.BUYER)), 403,
                        Browser.as(port, fixtures.member(Role.ADMIN)), 403,
                        Browser.visit(port), 401);
        outsiders.forEach((outsider, status) -> {
            assertThat(outsider.get(applications()).status()).isEqualTo(status);
            assertThat(outsider.get(PATH + "/applied").status()).isEqualTo(status);
            assertThat(apply(outsider, "저요").status()).isEqualTo(status);
        });
        assertThat(count(id)).isEqualTo(1);
    }

    private String applications() {
        return PATH + "/" + id + "/applications";
    }

    private Answer apply(Browser who, String message) {
        return who.post(applications(), Map.of("message", message));
    }

    /** 열흘 뒤에 방송하고 이틀 뒤에 마감하는 글을 올린다. */
    private long post() {
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(10);
        Map<String, Object> written =
                Map.of(
                        "productIds",
                        List.of(product),
                        "broadcastOn",
                        day.toString(),
                        "pay",
                        300_000,
                        "description",
                        "차분하게",
                        "applyUntil",
                        Instant.now().plus(2, ChronoUnit.DAYS).toString());
        return company.post(UUID.randomUUID(), PATH, written).data().path("id").asLong();
    }

    /** DB의 잠금을 기다리는 요청이 이만큼 생길 때까지 기다린다. */
    private void awaitBlocked(int requests) {
        await().atMost(Duration.ofSeconds(5))
                .until(
                        () ->
                                jdbc.sql(
                                                """
                                                SELECT count(*) FROM pg_stat_activity
                                                WHERE datname = current_database()
                                                  AND cardinality(pg_blocking_pids(pid)) > 0
                                                """)
                                        .query(Integer.class)
                                        .single(),
                        blocked -> blocked == requests);
    }

    private long count(long recruitment) {
        return jdbc.sql("SELECT count(*) FROM recruitment_applications WHERE recruitment_id = :id")
                .param("id", recruitment)
                .query(Long.class)
                .single();
    }

    private static List<Long> ids(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }
}
