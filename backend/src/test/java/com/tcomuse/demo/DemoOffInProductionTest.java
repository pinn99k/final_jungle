package com.tcomuse.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/** 시연 자료를 읽는 길이 배포 서버에 열리면 안 된다. */
@IntegrationTest
@ActiveProfiles("prod")
class DemoOffInProductionTest {

    @LocalServerPort private int port;

    @Test
    @DisplayName("T-06 배포 서버에서는 시연 방송을 찾는 주소가 열리지 않는다")
    void hidesDemo() {
        assertThat(Browser.visit(port).get("/api/dev/demo").status()).isEqualTo(404);
    }
}
