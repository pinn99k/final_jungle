package com.tcomuse.broadcast;

import java.time.Instant;

/** 첫 화면의 방송 하나. {@code product}는 상품을 담지 않은 방송이면 {@code null}이다. */
record LiveBroadcastResponse(
        long id, String title, String hostNickname, Instant startedAt, Product product) {

    record Product(String name, String imageUrl, int price) {}
}
