package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.List;

/**
 * 첫 화면의 방송 하나. {@code product}는 상품을 담지 않은 방송이면 {@code null}이다. {@code categories}는 담은 상품 모두의
 * 카테고리이고, 종류를 적은 상품이 없으면 비어 있다.
 */
record LiveBroadcastResponse(
        long id,
        String title,
        String hostNickname,
        Instant startedAt,
        Product product,
        List<String> categories) {

    record Product(String name, String imageUrl, int price) {}
}
