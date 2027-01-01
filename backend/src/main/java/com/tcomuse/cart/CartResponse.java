package com.tcomuse.cart;

import java.util.List;

/** 담은 것 전부. 같은 방송에서 담은 것끼리 이어지고, 방송과 상관없는 것이 맨 뒤다. */
record CartResponse(List<Item> items) {

    /**
     * 이름, 가격, 재고는 지금 상품의 것이다.
     *
     * @param companyNickname 파는 기업
     * @param optionName 고른 색과 크기. 나누지 않고 파는 상품이면 {@code null}이다
     * @param broadcast 이 방송으로 살 수 있는 때가 지났거나 상품 화면에서 담았으면 {@code null}
     */
    record Item(
            long optionId,
            long productId,
            String name,
            String companyNickname,
            String optionName,
            String imageUrl,
            int price,
            int stock,
            int quantity,
            CartBroadcast broadcast) {}

    /**
     * @param hostNickname 진행한 쇼호스트. 파는 기업이 직접 진행했으면 {@code null}
     */
    record CartBroadcast(long id, String title, boolean onAir, String hostNickname) {}
}
