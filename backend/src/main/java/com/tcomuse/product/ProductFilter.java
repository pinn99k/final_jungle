package com.tcomuse.product;

/** 상품 목록에서 고른 것. 고르지 않은 것은 {@code null}이고, 고른 것은 모두 맞아야 한다. 가격은 양쪽 끝을 넣는다. */
record ProductFilter(String category, Long kindId, Integer minPrice, Integer maxPrice) {

    boolean hasKinds() {
        return category != null || kindId != null;
    }
}
