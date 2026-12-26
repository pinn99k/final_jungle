package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/** 비밀번호 없이 다른 사람이 되는 길이 배포 서버에 열리면 안 된다. */
@IntegrationTest
@ActiveProfiles("prod")
class DevMemberOffInProductionTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-02 배포 서버에서는 쿠키를 넣어도 그 사람이 되지 못하고, 고를 사람도 보이지 않는다")
    void cannotChoose() {
        long admin = fixtures.member(Role.ADMIN);

        assertThat(Browser.as(port, admin).get("/api/auth/me").status()).isEqualTo(401);
        assertThat(Browser.as(port, admin).get("/api/dev/demo").status()).isEqualTo(404);
    }
}
