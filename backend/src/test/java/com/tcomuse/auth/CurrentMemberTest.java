package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class CurrentMemberTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-02 내 컴퓨터에서는 고른 사람으로 움직인다")
    void actsAsChosenMember() {
        long host = fixtures.member(Role.SHOWHOST);

        Answer me = Browser.as(port, host).get("/api/auth/me");

        assertThat(me.status()).isEqualTo(200);
        assertThat(me.data().path("id").asLong()).isEqualTo(host);
        assertThat(me.data().path("role").asText()).isEqualTo("SHOWHOST");
    }

    @ParameterizedTest(name = "쿠키 \"{0}\"")
    @DisplayName("T-02 고르지 않았거나 없는 사람을 고르면 로그인하지 않은 사람이다")
    @ValueSource(
            strings = {
                "",
                "DEV_MEMBER=",
                "DEV_MEMBER=999999999",
                "DEV_MEMBER=1 OR 1=1",
                "DEV_MEMBER=99999999999999999999"
            })
    void nobodyByDefault(String cookie) {
        Answer me = Browser.withCookie(port, cookie).get("/api/auth/me");

        assertThat(me.status()).isEqualTo(401);
        assertThat(me.errorCode()).isEqualTo("UNAUTHORIZED");
    }
}
