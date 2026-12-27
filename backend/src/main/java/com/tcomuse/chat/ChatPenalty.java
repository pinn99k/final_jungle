package com.tcomuse.chat;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** 도배로 받은 경고가 쌓일수록 오래 쉬게 하는 표. 표를 다 지나면 방송이 끝날 때까지 못 쓴다. */
final class ChatPenalty {

    private record Step(int times, Duration rest) {}

    // 10초씩 세 번, 1분씩 세 번. 그다음 경고부터 금지다.
    private static final List<Step> STEPS =
            List.of(new Step(3, Duration.ofSeconds(10)), new Step(3, Duration.ofMinutes(1)));

    private ChatPenalty() {}

    /**
     * 쓴 사람에게 보여 줄 경고.
     *
     * @param count 이 방송에서 지금까지 받은 경고
     * @param limit 이 횟수를 넘으면 벌이 무거워진다
     * @param nextRestSeconds 넘은 뒤에 쉬는 시간. 비어 있으면 방송이 끝날 때까지다
     */
    record Warning(int count, int limit, Long nextRestSeconds) {}

    /** 첫 경고부터 차례로 쉬는 시간. 경고가 이보다 많으면 금지다. */
    static List<Duration> rests() {
        return STEPS.stream()
                .flatMap(step -> Collections.nCopies(step.times(), step.rest()).stream())
                .toList();
    }

    /** 이미 금지된 사람에게는 더 알릴 것이 없어 비어 있다. */
    static Optional<Warning> warning(int count) {
        int limit = 0;
        for (int i = 0; i < STEPS.size(); i++) {
            limit += STEPS.get(i).times();
            if (count <= limit) {
                Long next = i + 1 < STEPS.size() ? STEPS.get(i + 1).rest().toSeconds() : null;
                return Optional.of(new Warning(count, limit, next));
            }
        }
        return Optional.empty();
    }
}
