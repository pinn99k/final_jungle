package com.tcomuse.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.LongStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class NotificationTest {

    private static final String PATH = "/api/notifications";
    private static final String UNREAD = PATH + "/unread-count";
    private static final String READ = PATH + "/read";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private NotificationService notifications;
    @Autowired private TransactionTemplate transaction;

    private long hostId;
    private Browser host;
    private long otherHostId;
    private Browser otherHost;

    @BeforeEach
    void members() {
        hostId = fixtures.member(Role.SHOWHOST);
        host = Browser.as(port, hostId);
        otherHostId = fixtures.member(Role.SHOWHOST);
        otherHost = Browser.as(port, otherHostId);
    }

    @Test
    @DisplayName("T-341-2 읽은 알림을 다시 보내도 안 읽음이 되지 않고, 못 받은 사람만 받는다")
    void sendsOnce() {
        send(1, hostId);
        host.post(READ, Map.of("upTo", Long.MAX_VALUE));

        send(1, hostId, otherHostId);

        assertThat(count(host.get(UNREAD))).isZero();
        assertThat(targets(list(host, ""))).containsExactly(1L);
        assertThat(count(otherHost.get(UNREAD))).isEqualTo(1);
    }

    @Test
    @DisplayName("T-341-3 화면에 뜬 것까지만 읽음이 되고, 다시 보내도 처음 읽은 때가 남는다")
    void readsUpTo() {
        send(1, hostId);
        send(2, hostId);
        long shown = ids(list(host, "")).getFirst();
        send(3, hostId);
        assertThat(count(host.get(UNREAD))).isEqualTo(3);

        Answer read = host.post(READ, Map.of("upTo", shown));
        Timestamp firstRead = readAt(shown);
        Answer again = host.post(READ, Map.of("upTo", shown));

        assertThat(count(read)).isEqualTo(1);
        assertThat(count(again)).isEqualTo(1);
        assertThat(count(host.get(UNREAD))).isEqualTo(1);
        assertThat(readAt(shown)).isEqualTo(firstRead);
        assertThat(list(host, "").path("notifications"))
                .extracting(each -> each.path("read").asBoolean())
                .containsExactly(false, true, true);
    }

    @Test
    @DisplayName("T-341-3 두 알림을 겹쳐 저장해도 화면에 뜨지 않은 것은 안 읽음으로 남는다")
    void keepsWhatWasNotShown() throws Exception {
        CompletableFuture<Void> second = new CompletableFuture<>();
        List<Long> shown =
                transaction.execute(status -> {
                    send(1, hostId);
                    // 첫 저장이 끝나기 전에 두 번째 마감이 온다.
                    second.completeAsync(() -> {
                        send(2, hostId);
                        return null;
                    });
                    waitUntilDoneOrBlocked(second);
                    return ids(list(host, ""));
                });
        second.get(10, TimeUnit.SECONDS);

        if (!shown.isEmpty()) {
            host.post(READ, Map.of("upTo", shown.getFirst()));
        }

        assertThat(targets(list(host, ""))).containsExactly(2L, 1L);
        assertThat(count(host.get(UNREAD))).isEqualTo(2 - shown.size());
    }

    @Test
    @DisplayName("T-341-3 번호 없이 읽음을 보내면 막는다")
    void needsNumber() {
        send(1, hostId);

        Answer answer = host.post(READ, Map.of());

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(count(host.get(UNREAD))).isEqualTo(1);
    }

    @Test
    @DisplayName("T-341-4 자기 알림만 보고 읽음으로 바꾼다")
    void onlyMine() {
        send(1, hostId, otherHostId);
        send(2, otherHostId);

        host.post(READ, Map.of("upTo", Long.MAX_VALUE));

        assertThat(count(host.get(UNREAD))).isZero();
        assertThat(targets(list(host, ""))).containsExactly(1L);
        assertThat(count(otherHost.get(UNREAD))).isEqualTo(2);
        assertThat(targets(list(otherHost, ""))).containsExactly(2L, 1L);

        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(list(buyer, "").path("notifications")).isEmpty();
        assertThat(count(buyer.get(UNREAD))).isZero();
        Browser visitor = Browser.visit(port);
        assertThat(visitor.get(PATH).status()).isEqualTo(401);
        assertThat(visitor.get(UNREAD).status()).isEqualTo(401);
        assertThat(visitor.post(READ, Map.of("upTo", 1)).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-341-5 알림이 많으면 겹치거나 빠지지 않게 이어서 읽는다")
    void pages() {
        LongStream.rangeClosed(1, 31).forEach(target -> send(target, hostId));

        JsonNode first = list(host, "");
        JsonNode second = list(host, "?before=" + first.path("nextBefore").asLong());

        assertThat(targets(first))
                .containsExactlyElementsOf(
                        LongStream.iterate(31, i -> i - 1).limit(30).boxed().toList());
        assertThat(targets(second)).containsExactly(1L);
        assertThat(second.path("nextBefore").isNull()).isTrue();
        assertThat(host.get(PATH + "?before=어제").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-341-5 서버가 모르는 종류가 섞여 있어도 목록이 열린다")
    void unknownKind() {
        send(1, hostId);
        jdbc.sql("UPDATE notifications SET kind = 'FROM_THE_FUTURE' WHERE member_id = :member")
                .param("member", hostId)
                .update();
        send(2, hostId);

        assertThat(targets(list(host, ""))).containsExactly(2L, 1L);
    }

    /** 다른 저장이 끝났거나, 지금 이 트랜잭션이 끝나기를 기다릴 때까지. 시작하지 않은 것을 기다리는 것으로 보지 않는다. */
    private void waitUntilDoneOrBlocked(CompletableFuture<Void> other) {
        Instant limit = Instant.now().plus(Duration.ofSeconds(10));
        while (!other.isDone() && !isBlockingSomeone()) {
            assertThat(Instant.now()).as("다른 저장이 시작되지 않음").isBefore(limit);
            LockSupport.parkNanos(Duration.ofMillis(20).toNanos());
        }
    }

    private boolean isBlockingSomeone() {
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM pg_locks
                        WHERE NOT granted AND pg_backend_pid() = ANY(pg_blocking_pids(pid)))
                        """)
                .query(Boolean.class)
                .single();
    }

    private void send(long target, Long... memberIds) {
        notifications.send(
                NotificationKind.RECRUITMENT_CLOSED, target, "마감됐어요", List.of(memberIds));
    }

    private static JsonNode list(Browser who, String query) {
        return who.get(PATH + query).data();
    }

    private static int count(Answer answer) {
        assertThat(answer.status()).isEqualTo(200);
        return answer.data().path("count").asInt();
    }

    private static List<Long> ids(JsonNode page) {
        return numbers(page, "id");
    }

    private static List<Long> targets(JsonNode page) {
        return numbers(page, "targetId");
    }

    private static List<Long> numbers(JsonNode page, String field) {
        return StreamSupport.stream(page.path("notifications").spliterator(), false)
                .map(each -> each.path(field).asLong())
                .toList();
    }

    private Timestamp readAt(long id) {
        return jdbc.sql("SELECT read_at FROM notifications WHERE id = :id")
                .param("id", id)
                .query(Timestamp.class)
                .single();
    }
}
