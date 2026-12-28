package com.tcomuse.product;

import com.tcomuse.product.ProductFacts.Fact;
import com.tcomuse.product.ProductFacts.Origin;
import java.util.List;

/**
 * 상품 상세.
 *
 * @param imageUrl 대표 사진
 * @param extraImageUrls 대표 사진 다음에 보일 사진. 보일 순서대로다
 * @param soldOut 모든 옵션의 재고가 없다
 * @param origin 이름 곁에 보일 원산지. 원산지를 알려야 하는 먹거리가 아니면 {@code null}이다
 * @param description 기업이 적은 설명. 적지 않았으면 {@code null}이다
 * @param features 파는 색과 크기, 소재처럼 손님이 고르기 전에 찾는 것. 적지 않은 것은 빠진다
 * @param notices 그 밖에 법으로 알려야 하는 것
 * @param options 살 때 고르는 색과 크기의 조합과 남은 수량. 나누지 않고 파는 상품은 둘 다 {@code null}인 하나뿐이다
 * @param broadcasts 이 상품이 나오는 방송 중인 방송. 없으면 비어 있다
 */
record ProductDetailResponse(
        long id,
        String name,
        String imageUrl,
        List<String> extraImageUrls,
        int price,
        String companyNickname,
        boolean soldOut,
        Origin origin,
        String description,
        List<Fact> features,
        List<Fact> notices,
        List<Option> options,
        List<LiveBroadcast> broadcasts) {

    record Option(long id, String color, String size, int stock) {

        ProductOption toProductOption() {
            return new ProductOption(color, size, stock);
        }
    }

    record LiveBroadcast(long id, String title, String hostNickname) {}
}
