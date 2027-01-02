package com.tcomuse.product;

import com.tcomuse.product.ProductFacts.Fact;
import java.util.List;

/**
 * 상품을 말로 소개할 때 보는 정보. 방송 대본을 쓸 때 읽는다. 재고는 넣지 않는다. 대본은 방송 하루 전에 써서 그사이 팔리면 틀린 말이 된다.
 *
 * @param kind 상품의 종류. 기업이 고르지 않았으면 {@code null}이다
 * @param description 기업이 적은 설명. 적지 않았으면 {@code null}이다
 * @param features 파는 색과 크기, 소재처럼 손님이 고르기 전에 찾는 것
 * @param notices 그 밖에 법으로 알려야 하는 것
 * @param blanks 기업이 적지 않은 것. 상품을 올릴 때 묻는 순서대로다
 */
public record ProductSheet(
        long id,
        String name,
        String kind,
        int price,
        String description,
        List<Fact> features,
        List<Fact> notices,
        List<Blank> blanks) {

    /** {@code choices}는 고를 수 있는 답이고, 글로 적는 칸이면 비어 있다. */
    public record Blank(String label, List<String> choices) {}
}
