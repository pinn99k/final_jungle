package com.tcomuse.product;

/**
 * 목록의 상품 하나.
 *
 * @param soldOut 모든 옵션의 재고가 없다
 * @param onAir 지금 방송 중인 방송에 담겨 있다
 */
record ProductCardResponse(
        long id,
        String name,
        String imageUrl,
        int price,
        String companyNickname,
        boolean soldOut,
        boolean onAir) {}
