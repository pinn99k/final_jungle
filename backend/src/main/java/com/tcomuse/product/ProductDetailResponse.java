package com.tcomuse.product;

import java.util.List;

/**
 * 상품 상세. {@code material}, {@code care}, {@code sizeGuide}는 기업이 적지 않았으면 {@code null}이다.
 *
 * @param soldOut 모든 옵션의 재고가 없다
 * @param options 살 때 고르는 색과 크기의 조합과 남은 수량. 나누지 않고 파는 상품은 둘 다 {@code null}인 하나뿐이다
 * @param broadcasts 이 상품이 나오는 방송 중인 방송. 없으면 비어 있다
 */
record ProductDetailResponse(
        long id,
        String name,
        String imageUrl,
        int price,
        String companyNickname,
        boolean soldOut,
        String material,
        String care,
        String sizeGuide,
        List<Option> options,
        List<LiveBroadcast> broadcasts) {

    record Option(long id, String color, String size, int stock) {}

    record LiveBroadcast(long id, String title, String hostNickname) {}
}
