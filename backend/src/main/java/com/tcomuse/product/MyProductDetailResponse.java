package com.tcomuse.product;

import java.util.List;

/**
 * 기업이 올린 상품에서 바꿀 수 있는 것.
 *
 * @param priceLocked 이 상품을 파는 방송이 있어 지금은 가격을 바꿀 수 없다
 */
record MyProductDetailResponse(
        long id, String name, int price, boolean priceLocked, List<Option> options) {

    record Option(long id, String color, String size, int stock) {}
}
