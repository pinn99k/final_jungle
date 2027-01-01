package com.tcomuse.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
    @DisplayName("T-15 Redis가 멈추면 로그인한 사람은 방송 보기도 곧 실패하고, 로그인하지 않은 사람은 방송을 본다")
    void visitorsSurviveRedisOutage() {
        String broadcast = "/api/broadcasts/" + fixtures.liveBroadcast(Instant.now()).getId();
        Browser visitor = Browser.visit(port);
        Browser buyer = Browser.as(port, fixtures.member(Role.BUYER));
        assertThat(buyer.get("/api/auth/me").status()).isEqualTo(200);

        redis.stop();

        for (String path : List.of("/api/auth/me", broadcast)) {
            Instant start = Instant.now();
            assertThat(buyer.get(path).status()).as(path).isEqualTo(500);
            assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(10));
        }
        assertThat(visitor.get("/api/health").status()).isEqualTo(200);
        assertThat(visitor.get(broadcast).status()).isEqualTo(200);
        // T-273-2 가입한 횟수를 세지 못하면 막지 않고 받는다.
        var newcomer =
                Map.of(
                        "email", "outage@example.com",
                        "password", "only-for-signup",
                        "nickname", "정전에가입한손님",
                        "termsVersion", SignupService.TERMS_VERSION,
                        "over14", true);
        assertThat(visitor.post("/api/auth/signup", newcomer).status()).isEqualTo(201);
    }
}
