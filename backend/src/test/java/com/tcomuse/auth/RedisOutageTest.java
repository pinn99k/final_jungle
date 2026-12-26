package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;

/** Redis를 실제로 멈춰 본다. 설정 하나를 달리해 다른 시험과 서버를 나눠 쓰지 않는다. */
@IntegrationTest
@TestPropertySource(properties = "spring.application.name=redis-outage-test")
@DirtiesContext
class RedisOutageTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private GenericContainer<?> redis;

    @Test
    @DisplayName("T-15 Redis가 멈추면 로그인한 요청은 오래 기다리지 않고 실패하고, 로그인 없는 요청은 된다")
    void visitorsSurviveRedisOutage() {
        Browser visitor = Browser.visit(port);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buyer.get("/api/auth/me").status()).isEqualTo(200);

        redis.stop();

        Instant start = Instant.now();
        Answer me = buyer.get("/api/auth/me");
        assertThat(me.status()).isEqualTo(500);
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(10));
        assertThat(visitor.get("/api/health").status()).isEqualTo(200);
    }
}
