package com.tcomuse.broadcast;

import java.util.List;

/** 방송에 담은 상품 하나. {@code material}, {@code care}, {@code sizeGuide}는 기업이 적지 않았으면 {@code null}이다. */
record BroadcastProduct(
        long id,
        String name,
        String imageUrl,
        int price,
        String material,
        String care,
        String sizeGuide,
        List<Option> options) {

    /** 색과 크기가 모두 {@code null}이면 '기본' 옵션이다. */
    record Option(long id, String color, String size, int stock) {}
}
