package com.tcomuse.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.EnabledIfDockerAvailable;

/**
 * 서버를 실제로 켜고 진짜 PostgreSQL과 Redis에 붙여, 브라우저처럼 HTTP와 웹소켓으로 확인하는 시험. Docker가 없는 PC에서는 건너뛰고 CI에서 실행한다.
 *
 * <p>이 표시를 단 시험은 서버와 DB 하나를 함께 쓴다. 서로 섞이지 않게 {@link Fixtures}로 자기 상품과 방송을 만들어 쓴다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@EnabledIfDockerAvailable
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "management.server.port=0",
            // 시간이 지난 임시 계정은 시험이 지울 때를 정한다. 저절로 지우면 지우기 전의 모습을 볼 수 없다.
            "app.guest.erase-every=PT24H",
            // .env에 진짜 테스트 키가 있어도 시험은 가짜 토스만 부른다.
            "app.toss.client-key=" + FakeToss.CLIENT_KEY,
            "app.toss.secret-key=" + FakeToss.SECRET_KEY,
            // 맡긴 방송의 단계가 시험 도중에 저절로 바뀌지 않게, 대본 쓰기는 시험이 직접 부른다.
            "app.ai-broadcast.write-scripts=false"
        })
@Import({IntegrationTest.Containers.class, Fixtures.class})
public @interface IntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    class Containers {

        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgres() {
            return new PostgreSQLContainer<>("postgres:16-alpine");
        }

        // 로컬·배포 Redis와 같은 알림 설정. 이것이 없으면 로그아웃해도 웹소켓이 닫히지 않는다.
        @Bean
        @ServiceConnection(name = "redis")
        GenericContainer<?> redis() {
            return new GenericContainer<>("redis:7-alpine")
                    .withCommand("redis-server", "--notify-keyspace-events", "Egx")
                    .withExposedPorts(6379);
        }

        @Bean
        DynamicPropertyRegistrar toss() {
            return registry -> registry.add("app.toss.url", FakeToss::url);
        }
    }
}
