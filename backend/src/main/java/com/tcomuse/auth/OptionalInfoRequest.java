package com.tcomuse.auth;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * 동의한 사람만 보내는 선택 정보. 셋 다 비워 둘 수 있다.
 *
 * @param consent 보고 동의한 문구의 버전. {@link OptionalInfoService#CONSENT_VERSION}이다
 */
record OptionalInfoRequest(
        @NotNull(message = "선택 정보를 저장하려면 동의가 필요합니다.") String consent,
        @Nullable List<String> interests,
        @Nullable Integer birthYear,
        @Nullable Gender gender) {}
