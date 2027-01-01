package com.tcomuse.product;

import java.util.List;

/**
 * 상품에 대해 한 말이 맞는지 견줄 때 보는 정보.
 *
 * @param kind 상품의 종류. 기업이 고르지 않았으면 {@code null}이다
 * @param description 기업이 적은 설명. 적지 않았으면 {@code null}이다
 * @param options 지금의 재고가 든 조합
 * @param answers 종류마다 물은 것에 기업이 적은 답
 */
public record ProductEvidence(
        long id,
        String name,
        String kind,
        int price,
        String description,
        List<ProductOption> options,
        List<Answer> answers) {

    /**
     * @param key 질문의 이름({@code product/questions.yml})
     * @param label 상품 화면에 보이는 칸 이름
     * @param value 상품 화면에 보이는 글
     * @param choice 고르는 질문이면 고른 말. 아니면 {@code null}이다
     */
    public record Answer(String key, String label, String value, String choice) {}
}
