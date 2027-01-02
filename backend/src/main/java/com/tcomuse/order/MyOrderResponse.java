package com.tcomuse.order;

import java.time.Instant;
import java.util.List;

/**
 * 산 사람이 보는 주문 하나. 취소한 것이 없으면 {@code canceledAt}이 {@code null}이다.
 *
 * @param canceledAt 마지막으로 취소한 때
 * @param totalAmount 살 때 낸 금액. 취소해도 그대로다
 * @param canceledAmount 그 가운데 지금까지 취소한 금액. 둘이 같으면 모두 취소한 주문이다
 * @param refundingAmount 취소한 금액 가운데 아직 돌려받지 못한 것. 토스에 다시 부탁하는 중이다
 */
record MyOrderResponse(
        long id,
        Instant orderedAt,
        Instant canceledAt,
        int totalAmount,
        int canceledAmount,
        int refundingAmount,
        List<Item> items) {

    record Broadcast(long id, String title, String hostNickname) {}

    /**
     * 이름과 가격은 살 때의 것이고, 사진은 지금 상품의 것이다.
     *
     * @param optionName 산 색과 크기. 나누지 않고 파는 상품이면 {@code null}이다
     * @param quantity 산 수. 취소해도 그대로다
     * @param broadcast 이 상품을 산 방송. 방송과 상관없이 샀으면 {@code null}이다
     */
    record Item(
            long id,
            long productId,
            String name,
            String optionName,
            String imageUrl,
            int unitPrice,
            int quantity,
            int canceledQuantity,
            Broadcast broadcast,
            Shipping shipping,
            InquirySeller inquirySeller) {}

    record InquirySeller(long id, String name) {}

    record Shipping(String status, String carrier, String trackingNumber) {}
}
