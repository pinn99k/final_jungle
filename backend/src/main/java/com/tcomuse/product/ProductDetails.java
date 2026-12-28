package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 종류마다 달리 적은 것을 저장할 자리로 나눈 것.
 *
 * @param others 표에 칸이 따로 없는 것. {@code products.details}에 묶어 담는다
 */
record ProductDetails(
        String material, String care, String sizeGuide, Map<String, JsonNode> others) {

    /**
     * @param answers {@link ProductForm#tidy}가 돌려준 것
     */
    static ProductDetails of(Map<String, JsonNode> answers) {
        Map<String, JsonNode> others = new LinkedHashMap<>(answers);
        return new ProductDetails(
                take(others, "material"), take(others, "care"), take(others, "sizeGuide"), others);
    }

    /** {@link #of}를 거꾸로 한 것. */
    Map<String, JsonNode> answers() {
        Map<String, JsonNode> answers = new LinkedHashMap<>(others);
        put(answers, "material", material);
        put(answers, "care", care);
        put(answers, "sizeGuide", sizeGuide);
        return answers;
    }

    private static void put(Map<String, JsonNode> answers, String key, String answer) {
        if (answer != null) {
            answers.put(key, JsonNodeFactory.instance.textNode(answer));
        }
    }

    private static String take(Map<String, JsonNode> answers, String key) {
        JsonNode answer = answers.remove(key);
        return answer == null ? null : answer.asText();
    }
}
