package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.List;

/**
 * 지금 방송 중인 방송 하나. {@code product}는 상품을 담지 않은 방송이면 {@code null}이다. {@code categories}와 {@code
 * kindIds}는 담은 상품 모두의 카테고리와 종류이고, 종류를 적은 상품이 없으면 비어 있다.
 */
record LiveBroadcastResponse(
        long id,
        String title,
        String hostNickname,
        Instant startedAt,
        Product product,
        List<String> categories,
        List<Long> kindIds) {

    record Product(String name, String imageUrl, int price) {}
}
