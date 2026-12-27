package com.tcomuse.product;

/**
 * 손님이 고를 수 있는 상품 종류 하나.
 *
 * @param category 손님에게 보이는 카테고리(패션)
 * @param domain 종류의 분야(의류). 패션이 아니면 카테고리와 같다
 */
record ProductKindResponse(long id, String category, String domain, String name) {}
