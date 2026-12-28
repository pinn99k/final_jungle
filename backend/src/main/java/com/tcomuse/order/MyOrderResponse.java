package com.tcomuse.order;

import java.time.Instant;
import java.util.List;

/**
 * 산 사람이 보는 주문 하나. 방송과 상관없이 샀으면 {@code broadcast}가, 취소하지 않았으면 {@code canceledAt}이 {@code null}이다.
 */
record MyOrderResponse(
        long id,
        Instant orderedAt,
        Instant canceledAt,
        int totalAmount,
        Broadcast broadcast,
        List<Item> items) {

    record Broadcast(long id, String title, String hostNickname) {}

    /** 이름과 가격은 살 때의 것이고, 사진은 지금 상품의 것이다. */
    record Item(long productId, String name, String imageUrl, int unitPrice, int quantity) {}
}
