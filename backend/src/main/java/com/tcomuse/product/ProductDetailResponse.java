package com.tcomuse.product;

import java.util.List;

/**
 * 상품 상세. {@code material}, {@code care}, {@code sizeGuide}는 기업이 적지 않았으면 {@code null}이다.
 *
 * @param soldOut 모든 옵션의 재고가 없다
 * @param options 살 때 쓰는 번호와 남은 수량. 색과 크기를 만들기 전에는 상품마다 하나다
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

    record Option(long id, int stock) {}

    record LiveBroadcast(long id, String title, String hostNickname) {}
}
