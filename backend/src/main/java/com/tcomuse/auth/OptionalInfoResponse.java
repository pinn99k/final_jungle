package com.tcomuse.auth;

import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

record OptionalInfoResponse(
        List<String> interests,
        @Nullable Integer birthYear,
        @Nullable Gender gender,
        Instant consentedAt) {}
