package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 때를 손으로 넣어, 언제부터 막고 언제 풀리는지 본다. */
class FloodGuardTest {

    private static final long JIMIN = 1;
    private static final long OTHER = 2;
    private static final Instant START = Instant.parse("2026-12-27T12:00:00Z");

    private final FloodGuard guard = new FloodGuard();

    @Test
    @DisplayName("T-162 같은 말은 30초에 두 번까지 쓰고, 세 번째부터 10초 동안 쉰다")
    void repeated() {
        assertThat(says(JIMIN, "저요!", 0)).isNull();
        assertThat(says(JIMIN, " 저요! ", 2)).isNull();
        assertThat(says(JIMIN, "저요!", 4)).isEqualTo("CHAT_REPEATED 10");

        // 쉬는 동안에는 다른 말도 못 쓴다. 자꾸 눌러도 쉬는 시간은 늘지 않는다.
        assertThat(says(JIMIN, "세탁기 돌려도 돼요?", 6)).isEqualTo("CHAT_REPEATED 8");
        assertThat(says(JIMIN, "세탁기 돌려도 돼요?", 13.5)).isEqualTo("CHAT_REPEATED 1");
        assertThat(says(JIMIN, "세탁기 돌려도 돼요?", 14)).isNull();

        // 풀린 뒤에도 30초 안에 쓴 두 번은 그대로 센다.
        assertThat(says(JIMIN, "저요!", 15)).isEqualTo("CHAT_REPEATED 10");
        assertThat(says(JIMIN, "저요!", 30)).isNull();
    }

    @Test
    @DisplayName("T-162 5초에 5개까지 쓰고, 여섯 번째부터 10초 동안 쉰다")
    void tooFast() {
        for (int i = 0; i < 5; i++) {
            assertThat(says(JIMIN, "글 " + i, i * 0.2)).isNull();
        }
        assertThat(says(JIMIN, "글 5", 4.9)).isEqualTo("CHAT_TOO_FAST 10");
        assertThat(says(JIMIN, "글 6", 14.9)).isNull();
    }

    @Test
    @DisplayName("T-162 1초에 하나씩 다른 말을 쓰는 사람은 막지 않는다")
    void steady() {
        for (int i = 0; i < 60; i++) {
            assertThat(says(JIMIN, "글 " + i, i)).isNull();
        }
    }

    @Test
    @DisplayName("T-162 한 사람이 쉬어도 다른 사람은 쓴다")
    void onlyTheFlooder() {
        for (int i = 0; i < 3; i++) {
            says(JIMIN, "사세요", i);
        }
        assertThat(says(OTHER, "사세요", 3)).isNull();
        assertThat(says(JIMIN, "사세요", 3)).isNotNull();
    }

    @Test
    @DisplayName("T-162 답을 못 받아 다시 보낸 글은 되풀이한 말로 세지 않는다")
    void resendIsNotRepeated() {
        UUID first = UUID.randomUUID();
        for (int i = 0; i < 4; i++) {
            assertThat(says(JIMIN, first, "저요!", i * 3)).isNull();
        }
        assertThat(says(JIMIN, "저요!", 12)).isNull();
        assertThat(says(JIMIN, "저요!", 13)).isEqualTo("CHAT_REPEATED 10");
    }

    @Test
    @DisplayName("T-162 같은 번호로 다시 보내도 너무 빠르면 쉰다")
    void resendTooFast() {
        UUID first = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            assertThat(says(JIMIN, first, "저요!", 0)).isNull();
        }
        assertThat(says(JIMIN, first, "저요!", 0)).isEqualTo("CHAT_TOO_FAST 10");
    }

    @Test
    @DisplayName("T-162 한동안 쓰지 않은 사람은 메모리에서 지우고, 쉬는 사람은 남긴다")
    void forgets() {
        says(JIMIN, "안녕하세요", 0);
        says(OTHER, "사세요", 0);
        says(OTHER, "사세요", 1);
        assertThat(says(OTHER, "사세요", 29)).isEqualTo("CHAT_REPEATED 10");

        guard.forgetQuiet(at(29));
        assertThat(guard.remembered()).isEqualTo(2);

        // 앞의 글은 모두 30초가 지났지만 아직 쉬는 중이다.
        guard.forgetQuiet(at(35));
        assertThat(guard.remembered()).isEqualTo(1);
        assertThat(says(OTHER, "안녕하세요", 35)).isEqualTo("CHAT_REPEATED 4");
        guard.forgetQuiet(at(39));
        assertThat(guard.remembered()).isZero();
    }

    /** 쓸 수 있으면 null, 쉬어야 하면 "까닭 남은 초". */
    private String says(long memberId, String body, double second) {
        return says(memberId, UUID.randomUUID(), body, second);
    }

    private String says(long memberId, UUID clientId, String body, double second) {
        Instant now = at(second);
        return guard.check(memberId, clientId, body, now)
                .map(rest -> rest.reason() + " " + rest.secondsLeft(now))
                .orElse(null);
    }

    private static Instant at(double second) {
        return START.plusMillis(Math.round(second * 1_000));
    }
}
