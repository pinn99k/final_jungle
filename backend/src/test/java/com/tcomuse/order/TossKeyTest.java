package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.order.PaymentStore.Refund;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class TossKeyTest {

    @ParameterizedTest
    @DisplayName("T-336-13 'API 개별 연동 키'의 테스트 키 한 쌍이 있을 때만 결제를 받는다")
    @CsvSource({
        "test_ck_1, test_sk_1, true",
        "'', '', false",
        "test_ck_1, '', false",
        "'', test_sk_1, false",
        "live_ck_1, live_sk_1, false",
        "test_ck_1, live_sk_1, false",
        "test_gck_1, test_gsk_1, false",
        "test_sk_1, test_ck_1, false"
    })
    void onlyTestKeys(String clientKey, String secretKey, boolean ready) {
        TossProperties toss =
                new TossProperties(
                        clientKey, secretKey, "http://localhost:1", Duration.ofSeconds(1));

        assertThat(new TossClient(toss, new ObjectMapper()).isReady()).isEqualTo(ready);
    }

    @ParameterizedTest
    @DisplayName("T-336-23 쓸 수 없는 키는 화면에도 토스에도 나가지 않는다")
    @MethodSource("wrongKeys")
    void neverLeaves(String clientKey, String secretKey) throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    requests.incrementAndGet();
                    exchange.sendResponseHeaders(500, -1);
                    exchange.close();
                });
        server.start();
        try {
            TossClient toss =
                    new TossClient(
                            new TossProperties(
                                    clientKey,
                                    secretKey,
                                    "http://localhost:" + server.getAddress().getPort(),
                                    Duration.ofSeconds(1)),
                            new ObjectMapper());
            Payment payment =
                    new Payment(
                            1,
                            UUID.randomUUID(),
                            Payment.Status.CONFIRMING,
                            "key",
                            90_000,
                            null,
                            Instant.now());

            assertThat(toss.isReady()).isFalse();
            assertThatThrownBy(toss::clientKey).isInstanceOf(IllegalStateException.class);
            assertThat(toss.confirm(payment).outcome()).isEqualTo(TossClient.Outcome.UNKNOWN);
            assertThat(toss.findOut(payment, () -> {}).outcome())
                    .isEqualTo(TossClient.Outcome.UNKNOWN);
            assertThat(toss.refund(new Refund(1, UUID.randomUUID(), "key", 90_000, 0, 0)).outcome())
                    .isEqualTo(TossClient.RefundOutcome.RETRY);
            assertThat(requests).hasValue(0);
        } finally {
            server.stop(0);
        }
    }

    private static Stream<Arguments> wrongKeys() {
        return Stream.of(
                Arguments.of("live_ck_1", "live_sk_1"),
                Arguments.of("test_ck_1", "live_sk_1"),
                Arguments.of("test_ck_", "test_sk_"),
                Arguments.of("test_ck_1", "test_sk_1 "),
                Arguments.of("test_ck_1", "test_sk_1\r"),
                Arguments.of("test_ck_1\n", "test_sk_1"),
                Arguments.of("test_ck_1", "test_sk_1 test_sk_2"));
    }
}
