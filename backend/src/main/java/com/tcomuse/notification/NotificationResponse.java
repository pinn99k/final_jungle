package com.tcomuse.notification;

import java.time.Instant;

/** {@code kind}는 글자 그대로 준다. 새 종류를 저장한 뒤 배포를 되돌려도, 모르는 종류 하나 때문에 목록 전체를 못 읽지 않게 한다. */
record NotificationResponse(
        long id, String kind, long targetId, String message, Instant createdAt, boolean read) {}
