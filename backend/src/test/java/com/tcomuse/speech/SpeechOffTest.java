package com.tcomuse.speech;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/** 아무 설정도 하지 않은 서버. */
@IntegrationTest
class SpeechOffTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-125 설정을 켜지 않으면 표를 주지 않고, 화면에도 켜졌다고 알리지 않는다")
    void givesNoTicketByDefault() {
        long company = fixtures.member(Role.COMPANY);
        long id = fixtures.scheduledBroadcast(company, company, Instant.now()).getId();
        Browser host = Browser.as(port, company);
        host.post("/api/broadcasts/" + id + "/start");

        Answer answer = host.post("/api/broadcasts/" + id + "/speech-ticket");
        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.data().isNull()).isTrue();
        JsonNode broadcast = host.get("/api/broadcasts/" + id).data();
        assertThat(broadcast.path("status").asText()).isEqualTo("LIVE");
        assertThat(broadcast.path("speechToText").isBoolean()).isTrue();
        assertThat(broadcast.path("speechToText").asBoolean()).isFalse();
    }
}
