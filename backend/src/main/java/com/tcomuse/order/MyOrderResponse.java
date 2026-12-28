package com.tcomuse.order;

import java.time.Instant;
import java.util.List;

/** 산 사람이 보는 주문 하나. 방송과 상관없이 샀으면 {@code broadcast}가 {@code null}이다. */
record MyOrderResponse(
        long id, Instant orderedAt, int totalAmount, Broadcast broadcast, List<Item> items) {

    record Broadcast(long id, String title, String hostNickname) {}

    /**
     * 이름과 가격은 살 때의 것이고, 사진은 지금 상품의 것이다.
     *
     * @param optionName 산 색과 크기. 나누지 않고 파는 상품이면 {@code null}이다
     */
    record Item(
            long productId,
            String name,
            String optionName,
            String imageUrl,
            int unitPrice,
            int quantity) {}
}
