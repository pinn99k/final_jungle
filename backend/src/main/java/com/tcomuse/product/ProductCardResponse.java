package com.tcomuse.product;

/**
 * 목록의 상품 하나.
 *
 * @param soldOut 모든 옵션의 재고가 없다
 * @param broadcastId 이 상품이 나오는 방송 중인 방송. 여럿이면 가장 최근에 켠 것이고, 없으면 {@code null}이다
 */
record ProductCardResponse(
        long id,
        String name,
        String imageUrl,
        int price,
        String companyNickname,
        boolean soldOut,
        Long broadcastId) {}
