package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class BroadcastApiTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-01 로그인하지 않아도 방송의 제목과 상태를 읽는다")
    void anyoneReads() {
        Broadcast broadcast = fixtures.liveBroadcast(Instant.parse("2026-12-26T11:00:00Z"));

        Answer answer = Browser.visit(port).get("/api/broadcasts/" + broadcast.getId());

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().path("id").asLong()).isEqualTo(broadcast.getId());
        assertThat(answer.data().path("title").asText()).isEqualTo("시험 방송");
        assertThat(answer.data().path("status").asText()).isEqualTo("LIVE");
        assertThat(answer.data().path("startedAt").asText()).isEqualTo("2026-12-26T11:00:00Z");
    }

    @Test
    @DisplayName("T-01 없는 방송과 숫자가 아닌 주소는 까닭을 알려 준다")
    void explainsWhyNot() {
        Answer missing = Browser.visit(port).get("/api/broadcasts/999999999");
        assertThat(missing.status()).isEqualTo(404);
        assertThat(missing.errorCode()).isEqualTo("NOT_FOUND");

        Answer notNumber = Browser.visit(port).get("/api/broadcasts/abc");
        assertThat(notNumber.status()).isEqualTo(400);
        assertThat(notNumber.errorCode()).isEqualTo("VALIDATION_ERROR");
    }
}
