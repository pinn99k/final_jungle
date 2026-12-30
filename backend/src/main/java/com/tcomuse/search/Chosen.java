package com.tcomuse.search;

import com.tcomuse.product.ProductSort;

/**
 * 찾은 상품에서 손님이 버튼으로 고른 것. 문장에 적은 가격과 달리, 맞는 상품이 없어도 풀지 않는다.
 *
 * @param sort 고르지 않으면 {@code null}이고 잘 맞는 순이다
 */
record Chosen(ProductSort sort, Integer minPrice, Integer maxPrice) {

    static final Chosen NOTHING = new Chosen(null, null, null);
}
