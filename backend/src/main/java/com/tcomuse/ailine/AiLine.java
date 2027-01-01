package com.tcomuse.ailine;

import java.util.List;
import java.util.Map;

/**
 * AI 진행자가 하려는 말 한마디.
 *
 * @param situation 방송 전에 쓴 대본이면 {@code script}, 방송 중에 새로 쓴 말이면 {@code live}
 * @param productId 무엇에 대한 말인지. 상품과 상관없으면 {@code null}이다
 * @param facts 근거로 쓴 정보의 이름. {@code p7.무게}는 7번 상품의 '무게' 칸이고, 이름, 가격, 설명, 재고는 {@code p7.name},
 *     {@code p7.price}, {@code p7.description}, {@code p7.stock}이다. {@code q1}은 {@code answers}의
 *     답이다
 * @param answers 방송 중에 기업이 적은 답
 */
public record AiLine(
        long broadcastId,
        Long productId,
        String situation,
        String text,
        List<String> facts,
        Map<String, String> answers) {

    // 로그에 실수로 찍혀도 할 말과 기업의 답이 남지 않게 한다.
    @Override
    public String toString() {
        return "AiLine[broadcastId=" + broadcastId + ", productId=" + productId + "]";
    }
}
