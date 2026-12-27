package com.tcomuse.order;

import java.util.List;

/** 주문 한 묶음. {@code nextBefore}를 {@code before}로 보내면 다음 묶음이고, 더 없으면 {@code null}이다. */
record MyOrderPageResponse(List<MyOrderResponse> orders, Long nextBefore) {

    /** 한 개 더 읽어 온 목록을 받는다. 더 있는지를 다시 묻지 않고 안다. */
    static MyOrderPageResponse of(List<MyOrderResponse> oneMore, int size) {
        if (oneMore.size() <= size) {
            return new MyOrderPageResponse(oneMore, null);
        }
        List<MyOrderResponse> orders = oneMore.subList(0, size);
        return new MyOrderPageResponse(orders, orders.getLast().id());
    }
}
