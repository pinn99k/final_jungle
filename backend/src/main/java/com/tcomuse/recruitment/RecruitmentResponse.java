package com.tcomuse.recruitment;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 모집 글 하나.
 *
 * @param open 모집 중인가. 기업이 직접 마감했거나 {@code applyUntil}이 지나면 아니다
 * @param application 이 글을 읽는 쇼호스트의 지원. 지원하지 않았거나 기업이 읽으면 {@code null}이다
 * @param products 소개할 순서대로다. 이름과 가격은 지금 상품의 것이다
 */
record RecruitmentResponse(
        long id,
        String companyNickname,
        LocalDate broadcastOn,
        int pay,
        String description,
        Instant applyUntil,
        boolean open,
        Application application,
        List<Product> products) {

    record Application(String message, Instant appliedAt) {}

    record Product(long id, String name, String imageUrl, int price) {}
}
