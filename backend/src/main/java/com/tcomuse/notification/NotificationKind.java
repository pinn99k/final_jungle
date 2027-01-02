package com.tcomuse.notification;

/** 알림의 종류. {@code targetId}가 무엇의 번호인지도 종류가 정한다. 새 종류는 {@code docs/erd.md}의 알림 표에도 더한다. */
public enum NotificationKind {
    /** 지원한 모집이 마감됐다. 대상은 모집 글이다. */
    RECRUITMENT_CLOSED,
    /** 작성한 상품 문의에 판매자가 답했다. 대상은 개인별 문의 번호다. */
    PRODUCT_INQUIRY_ANSWERED
}
