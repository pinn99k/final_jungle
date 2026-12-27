package com.tcomuse.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/** 시험에 쓰는 브라우저가 진짜 브라우저처럼 움직이는지 본다. */
@IntegrationTest
class BrowserTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-11 로그아웃하면 서버가 지우라고 한 쿠키를 다시 보내지 않는다")
    void forgetsDeletedCookies() {
        Browser browser = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(browser.cookieHeader()).contains("SESSION=");

        assertThat(browser.post("/api/auth/logout").status()).isEqualTo(200);

        assertThat(browser.cookieHeader()).doesNotContain("SESSION");
    }
}
