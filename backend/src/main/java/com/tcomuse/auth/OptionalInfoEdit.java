package com.tcomuse.auth;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * 이미 동의한 사람이 고친 선택 정보. 셋 다 비워 둘 수 있다.
 *
 * @param consentedAt 고친 화면이 읽은, 동의한 때. 그 동의가 아직 있을 때만 고친다
 */
record OptionalInfoEdit(
        @NotNull(message = "언제 동의한 것을 고치는지 필요합니다.") Instant consentedAt,
        @Nullable List<String> interests,
        @Nullable Integer birthYear,
        @Nullable Gender gender) {}
