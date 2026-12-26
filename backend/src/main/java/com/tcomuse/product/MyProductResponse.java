package com.tcomuse.product;

/** 기업이 올린 상품 하나. */
record MyProductResponse(long id, String name, String imageUrl, int price) {}
