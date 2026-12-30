package com.tcomuse.product;

/** 상품 목록의 순서. 같은 자리에서는 최근에 올린 것이 앞에 온다. */
enum ProductSort {
    NEWEST,
    /** 최근 7일 동안 산 사람이 많은 것부터. 산 사람이 없는 상품은 그 뒤에 최근 것부터 온다. */
    TRENDING,
    /** 지금까지 산 사람이 많은 것부터. */
    POPULAR,
    PRICE_LOW,
    PRICE_HIGH
}
