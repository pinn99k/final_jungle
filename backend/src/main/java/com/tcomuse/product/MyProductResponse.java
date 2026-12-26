package com.tcomuse.product;

/** 기업이 올린 상품 하나. {@code stock}은 모든 옵션의 재고를 더한 것이다. */
record MyProductResponse(long id, String name, String imageUrl, int price, int stock) {}
