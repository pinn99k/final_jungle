package com.tcomuse.product;

import java.util.List;

/** 확인을 마쳐 저장하기만 하면 되는 상품. */
record ProductToAdd(
        String name,
        int price,
        int stock,
        String description,
        Long kindId,
        List<String> tags,
        ProductDetails details) {

    static ProductToAdd of(ProductRequest written, ProductDetails details, List<String> tags) {
        return new ProductToAdd(
                written.name().strip(),
                written.price(),
                written.stock(),
                blankToNull(written.description()),
                written.kindId(),
                tags,
                details);
    }

    // 적지 않은 것은 비워 둔다. AI가 빈 글을 근거로 쓰지 않는다.
    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
