package com.tcomuse.wish;

import java.time.Instant;
import java.util.List;

/** 내가 찜한 상품 목록. 최근 찜한 순으로 온다. */
record WishListResponse(List<Item> items) {

    /**
     * 찜한 상품 하나.
     *
     * @param priceDrop 찜할 때보다 가격이 내렸으면 내린 금액, 같거나 올랐으면 0
     * @param soldOut 모든 옵션의 재고가 없다
     */
    record Item(
            long productId,
            String name,
            String imageUrl,
            String companyNickname,
            int currentPrice,
            int wishedPrice,
            int priceDrop,
            boolean soldOut,
            Instant wishedAt) {}
}
