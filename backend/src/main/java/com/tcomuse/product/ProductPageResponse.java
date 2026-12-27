package com.tcomuse.product;

import java.util.List;

/**
 * 상품 목록의 한 묶음.
 *
 * @param nextBefore 이어서 읽을 때 {@code before}로 보낼 번호. 더 없으면 {@code null}이다
 */
record ProductPageResponse(List<ProductCardResponse> products, Long nextBefore) {

    /** {@code found}는 더 있는지 알 수 있게 {@code size}보다 하나 많이 읽은 것이다. */
    static ProductPageResponse of(List<ProductCardResponse> found, int size) {
        if (found.size() <= size) {
            return new ProductPageResponse(found, null);
        }
        List<ProductCardResponse> products = found.subList(0, size);
        return new ProductPageResponse(products, products.getLast().id());
    }
}
