package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** 녹화 준비 중에도 삭제할 수 있으므로, 시청자의 재생 가능 여부와 구분한다. */
enum ReplayManagement {
    NONE,
    DELETABLE,
    DELETED;

    static final Duration RETENTION = Duration.ofDays(7);

    static boolean isAdmin(Optional<CurrentMember> viewer) {
        return viewer.filter(member -> member.role() == Role.ADMIN).isPresent();
    }

    static ReplayManagement of(Instant endedAt, EndReason reason, Instant deletedAt, Instant now) {
        if (deletedAt != null) return DELETED;
        if (endedAt != null
                && (reason == EndReason.HOST || reason == EndReason.TIME_LIMIT)
                && now.isBefore(endedAt.plus(RETENTION))) {
            return DELETABLE;
        }
        return NONE;
    }
}
