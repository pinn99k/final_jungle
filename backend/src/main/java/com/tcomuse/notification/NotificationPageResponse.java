package com.tcomuse.notification;

import java.util.List;

/** 알림 한 묶음. {@code nextBefore}를 {@code before}로 보내면 다음 묶음이고, 더 없으면 {@code null}이다. */
record NotificationPageResponse(List<NotificationResponse> notifications, Long nextBefore) {

    /** 한 개 더 읽어 온 목록을 받는다. 더 있는지를 다시 묻지 않고 안다. */
    static NotificationPageResponse of(List<NotificationResponse> oneMore, int size) {
        if (oneMore.size() <= size) {
            return new NotificationPageResponse(oneMore, null);
        }
        List<NotificationResponse> page = oneMore.subList(0, size);
        return new NotificationPageResponse(page, page.getLast().id());
    }
}
