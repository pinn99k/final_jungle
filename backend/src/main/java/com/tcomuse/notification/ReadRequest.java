package com.tcomuse.notification;

import jakarta.validation.constraints.NotNull;

/** {@code upTo}는 화면에 뜬 가장 새 알림의 번호다. */
record ReadRequest(@NotNull Long upTo) {}
