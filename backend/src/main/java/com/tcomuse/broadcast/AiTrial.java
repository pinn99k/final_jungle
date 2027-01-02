package com.tcomuse.broadcast;

import java.time.Duration;
import java.time.Instant;

/**
 * 시험 방송 한 번.
 *
 * @param broadcastId 켜기 전에 끝났으면 방송을 지워 {@code null}이다
 * @param firstSoundAt 첫 말의 소리가 나기 시작한 때. 아직이면 {@code null}이다
 * @param liveAt 방송을 켠 때. 아직이면 {@code null}이다
 * @param closed 방송은 이미 끝났는지. 운영자가 끝냈을 때처럼 시험보다 먼저 끝날 수 있다
 * @param written 대본을 다 썼는지
 */
record AiTrial(
        long id,
        Long broadcastId,
        long starterId,
        Instant createdAt,
        Instant firstSoundAt,
        Instant endedAt,
        End endReason,
        Instant liveAt,
        boolean closed,
        boolean written) {

    /** 방송하는 시간. 첫 소리부터 센다. */
    static final Duration LENGTH = Duration.ofMinutes(5);

    /** 임시. 누른 때부터 이만큼 지나도 켜지지 않으면 그만둔다. 대본을 기다리는 5분에 소리를 만드는 시간을 더했다. */
    static final Duration LONGEST_WAIT = Duration.ofMinutes(8);

    enum End {
        /** 5분이 됐거나 진행자가 마지막 인사를 마쳤다. */
        DONE,
        /** 시험하던 사람이 멈췄다. */
        STOPPED,
        /** AI가 대본을 쓰지 못했다. */
        SCRIPT,
        /** AI나 목소리가 안 되어 진행자가 멈췄다. */
        HOST,
        /** 오늘 쓸 돈이 모자란다. */
        MONEY,
        /** 너무 오래 켜지지 않았다. */
        LATE
    }

    enum Step {
        /** AI가 대본을 쓴다. */
        WRITING,
        /** 첫 이야기의 소리를 만든다. */
        VOICING,
        LIVE,
        ENDED
    }

    Step step() {
        if (endedAt != null) {
            return Step.ENDED;
        }
        if (liveAt != null) {
            return Step.LIVE;
        }
        return written ? Step.VOICING : Step.WRITING;
    }

    /** 늦어도 이때는 끝난다. 켜기 전에는 가장 오래 걸릴 때로 센다. */
    Instant endsBy() {
        if (firstSoundAt != null) {
            return firstSoundAt.plus(LENGTH);
        }
        return (liveAt != null ? liveAt : createdAt.plus(LONGEST_WAIT)).plus(LENGTH);
    }

    /** 지금 끝내야 하는 까닭. 더 해도 되면 {@code null}이다. */
    End over(Instant now) {
        if (liveAt == null) {
            return now.isBefore(createdAt.plus(LONGEST_WAIT)) ? null : End.LATE;
        }
        return closed || !now.isBefore(endsBy()) ? End.DONE : null;
    }
}
