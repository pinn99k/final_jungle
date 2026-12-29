package com.tcomuse.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ClosedRecruitmentTest {

    private static final String PATH = "/api/recruitments";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private ClosedRecruitmentNotifier notifier;

    private final LocalDate day = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(10);
    private long companyId;
    private Browser company;
    private long product;
    private Browser host;
    private Browser otherHost;

    @BeforeEach
    void members() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        product = fixtures.product(companyId, 39_000, 10).id();
        host = Browser.as(port, fixtures.member(Role.SHOWHOST));
        otherHost = Browser.as(port, fixtures.member(Role.SHOWHOST));
    }

    @Test
    @DisplayName("T-341-1 기업이 마감하면 지원한 쇼호스트에게만 바로 알린다")
    void tellsApplicantsAtOnce() {
        long id = post();
        long notMine = post();
        apply(host, id);
        apply(otherHost, notMine);

        company.post(PATH + "/" + id + "/close");

        JsonNode mine = notificationsOf(host);
        assertThat(mine).hasSize(1);
        JsonNode told = mine.get(0);
        assertThat(told.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder(
                        "id", "kind", "targetId", "message", "createdAt", "read");
        assertThat(told.path("kind").asText()).isEqualTo("RECRUITMENT_CLOSED");
        assertThat(told.path("targetId").asLong()).isEqualTo(id);
        assertThat(told.path("message").asText())
                .isEqualTo(
                        "지원한 %s의 %d월 %d일 방송 모집이 마감됐어요"
                                .formatted(
                                        Fixtures.nicknameOf(companyId),
                                        day.getMonthValue(),
                                        day.getDayOfMonth()));
        assertThat(told.path("read").asBoolean()).isFalse();
        assertThat(notificationsOf(otherHost)).as("모집 중인 글에 지원한 사람").isEmpty();
        assertThat(notificationsOf(company)).as("마감한 기업").isEmpty();
    }

    @Test
    @DisplayName("T-341-1 시각이 지나 마감된 글은 서버가 찾아서 알리고, 모집 중인 글은 알리지 않는다")
    void tellsWhenTimeIsUp() {
        long expired = post();
        long open = post();
        long nobody = post();
        apply(host, expired);
        apply(otherHost, expired);
        apply(host, open);
        expire(expired);
        expire(nobody);

        notifier.announceOverdue();

        for (Browser each : List.of(host, otherHost)) {
            JsonNode told = notificationsOf(each);
            assertThat(told).hasSize(1);
            assertThat(told.get(0).path("targetId").asLong()).isEqualTo(expired);
        }
    }

    @Test
    @DisplayName("T-341-2 마감을 여러 번 누르고 서버가 함께 찾아도 알림은 하나이고, 읽은 것이 되살아나지 않는다")
    void tellsOnce() {
        long id = post();
        apply(host, id);
        apply(otherHost, id);

        List<CompletableFuture<Void>> together =
                IntStream.range(0, 6)
                        .boxed()
                        .flatMap(i ->
                                Stream.of(
                                        CompletableFuture.runAsync(
                                                () -> company.post(PATH + "/" + id + "/close")),
                                        CompletableFuture.runAsync(notifier::announceOverdue)))
                        .toList();
        together.forEach(CompletableFuture::join);
        JsonNode told = notificationsOf(host);
        assertThat(told).hasSize(1);
        host.post("/api/notifications/read", Map.of("upTo", told.get(0).path("id").asLong()));

        notifier.announceOverdue();
        company.post(PATH + "/" + id + "/close");

        assertThat(notificationsOf(host)).hasSize(1);
        assertThat(notificationsOf(host).get(0).path("read").asBoolean()).isTrue();
        assertThat(notificationsOf(otherHost)).hasSize(1);
    }

    @Test
    @DisplayName("T-341-2 알리지 못하고 남은 지원자만 다음 차례에 알린다")
    void tellsTheRest() {
        long id = post();
        apply(host, id);
        company.post(PATH + "/" + id + "/close");
        // 마감과 겹쳐 늦게 저장된 지원.
        jdbc.sql(
                        """
                        INSERT INTO recruitment_applications (recruitment_id, showhost_id, created_at)
                        VALUES (:id, :host, now())
                        """)
                .param("id", id)
                .param("host", idOf(otherHost))
                .update();

        notifier.announceOverdue();

        assertThat(notificationsOf(host)).hasSize(1);
        assertThat(notificationsOf(otherHost)).hasSize(1);
    }

    private static JsonNode notificationsOf(Browser who) {
        return who.get("/api/notifications").data().path("notifications");
    }

    private static long idOf(Browser who) {
        return who.get("/api/auth/me").data().path("id").asLong();
    }

    private static void apply(Browser who, long id) {
        assertThat(who.post(PATH + "/" + id + "/applications", Map.of()).status()).isEqualTo(201);
    }

    private void expire(long id) {
        jdbc.sql("UPDATE recruitments SET apply_until = now() - interval '1 second' WHERE id = :id")
                .param("id", id)
                .update();
    }

    /** 열흘 뒤에 방송하고 이틀 뒤에 마감하는 글을 올린다. */
    private long post() {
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
}
