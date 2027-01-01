package com.tcomuse.order;

import java.time.Instant;
import java.util.List;

/** 다른 기업의 금액이나 구매자 정보가 섞이지 않도록 판매한 품목만으로 계산한다. */
record SellerOrder(
        long id,
        Instant orderedAt,
        Status status,
        int subtotal,
        int canceledAmount,
        List<Item> items,
        Instant preparedAt,
        String carrier,
        String trackingNumber,
        Instant shippedAt) {

    enum Status {
        NEW,
        PREPARING,
        SHIPPED,
        CANCELED
    }

    record Item(
            long id,
            String name,
            String optionName,
            int unitPrice,
            int quantity,
            int canceledQuantity) {
        int remaining() {
            return quantity - canceledQuantity;
        }
    }

    record Page(List<SellerOrder> orders, Long nextBefore) {}
}
