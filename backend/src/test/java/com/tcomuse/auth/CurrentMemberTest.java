package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
class CurrentMemberTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-02 로그인한 사람으로 움직인다")
    void actsAsLoggedInMember() {
        long host = fixtures.member(Role.SHOWHOST);

        Answer me = Browser.as(port, host).get("/api/auth/me");

        assertThat(me.status()).isEqualTo(200);
        assertThat(me.data().path("id").asLong()).isEqualTo(host);
        assertThat(me.data().path("role").asText()).isEqualTo("SHOWHOST");
    }

    // 로그인이 생기기 전에는 이 쿠키에 적힌 회원을 그대로 믿었다. 되살아나면 비밀번호 없이 남이 될 수 있다.
    @Test
    @DisplayName("T-02 쿠키에 회원 번호를 적어도 그 사람이 되지 못한다")
    void cannotBecomeSomeoneByCookie() {
        long admin = fixtures.member(Role.ADMIN);

        for (String cookie : new String[] {"DEV_MEMBER", "SESSION"}) {
            Answer me = Browser.withCookie(port, cookie, Long.toString(admin)).get("/api/auth/me");
            assertThat(me.status()).as(cookie).isEqualTo(401);
            assertThat(me.errorCode()).as(cookie).isEqualTo("UNAUTHORIZED");
        }
    }
}
