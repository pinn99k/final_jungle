package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.LongStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class AdminBroadcastTest {

    private static final String ENDED = "/api/admin/broadcasts/ended";
    private static final String NOTE = "위험한 말을 되풀이함";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Instant now;
    private long companyId;
    private long hostId;
    private long operatorId;

    @BeforeEach
    void members() {
        now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        companyId = fixtures.member(Role.COMPANY);
        hostId = fixtures.member(Role.SHOWHOST);
        operatorId = fixtures.member(Role.ADMIN);
    }

    @Test
    @DisplayName("T-56 운영자가 아니면 끝난 방송 목록을 볼 수 없다")
    void onlyOperators() {
        assertThat(Browser.visit(port).get(ENDED).status()).isEqualTo(401);
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.COMPANY)) {
            assertThat(Browser.as(port, fixtures.member(role)).get(ENDED).status())
                    .as(role.name())
                    .isEqualTo(403);
        }
    }

    @Test
    @DisplayName("T-59 끝난 이유는 진행한 쇼호스트와 맡긴 기업의 내 방송에만 나온다")
    void onlyTheirNote() {
        long stopped = ended(now, "OPERATOR");
        long finished = ended(now, "HOST");
        note(stopped);

        for (long member : List.of(hostId, companyId)) {
            Answer mine = Browser.as(port, member).get("/api/broadcasts/mine");
            JsonNode seen = find(mine, stopped);
            assertThat(seen.path("endNote").asText()).isEqualTo(NOTE);
            assertThat(seen.path("endReason").asText()).isEqualTo("OPERATOR");
            assertThat(Instant.parse(seen.path("endedAt").asText())).isEqualTo(now);
            assertThat(find(mine, finished).path("endNote").isNull()).isTrue();
        }
        long otherHost = fixtures.member(Role.SHOWHOST);
        fixtures.scheduledBroadcast(companyId, otherHost, now);
        for (long other : List.of(otherHost, fixtures.member(Role.COMPANY))) {
            assertThat(Browser.as(port, other).get("/api/broadcasts/mine").body().toString())
                    .doesNotContain(NOTE);
        }
        for (String path : List.of("/api/broadcasts", "/api/broadcasts/" + stopped)) {
            assertThat(Browser.visit(port).get(path).body().toString())
                    .doesNotContain(NOTE, "endNote", "operator");
        }
    }

    @Test
    @DisplayName("T-60 운영자는 최근에 끝난 방송 20개와 어떻게 끝났는지를 본다")
    void seesRecentlyEnded() {
        List<Long> ids =
                LongStream.range(0, 21).mapToObj(i -> ended(now.plusMillis(i), "HOST")).toList();
        long last = ended(now.plusMillis(21), "OPERATOR");
        note(last);

        Answer answer = Browser.as(port, operatorId).get(ENDED);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data()).hasSize(20);
        JsonNode first = answer.data().path(0);
        assertThat(first.path("id").asLong()).isEqualTo(last);
        assertThat(first.path("title").asText()).isEqualTo("시험 방송");
        assertThat(Instant.parse(first.path("endedAt").asText())).isEqualTo(now.plusMillis(21));
        assertThat(first.path("endReason").asText()).isEqualTo("OPERATOR");
        assertThat(first.path("endNote").asText()).isEqualTo(NOTE);
        assertThat(answer.data().path(1).path("id").asLong()).isEqualTo(ids.get(20));
        assertThat(answer.data().path(1).path("endReason").asText()).isEqualTo("HOST");
        assertThat(answer.data().path(1).path("endNote").isNull()).isTrue();
        assertThat(answer.data().path(19).path("id").asLong()).isEqualTo(ids.get(2));
    }

    private long ended(Instant at, String reason) {
        long id = fixtures.scheduledBroadcast(companyId, hostId, at).getId();
        jdbc.sql(
                        """
                        UPDATE broadcasts
                        SET status = 'ENDED', started_at = :at, ended_at = :at, end_reason = :reason
                        WHERE id = :id
                        """)
                .param("at", Timestamp.from(at))
                .param("reason", reason)
                .param("id", id)
                .update();
        return id;
    }

    private void note(long broadcastId) {
        jdbc.sql("INSERT INTO broadcast_incidents VALUES (:broadcast, :operator, :note, now())")
                .param("broadcast", broadcastId)
                .param("operator", operatorId)
                .param("note", NOTE)
                .update();
    }

    private static JsonNode find(Answer answer, long id) {
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .filter(each -> each.path("id").asLong() == id)
                .findFirst()
                .orElseThrow();
    }
}
