package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 한 종류의 상품을 올릴 때 더 묻는 것.
 *
 * @param basis 알려야 한다고 정한 법의 이름
 * @param features 손님이 자주 묻는 것. 비워도 된다
 * @param notices 법으로 알려야 하는 것
 */
record ProductForm(
        String name, String basis, List<ProductQuestion> features, List<ProductQuestion> notices) {

    Stream<ProductQuestion> questions() {
        return Stream.concat(features.stream(), notices.stream());
    }

    /** 적은 것만 다듬어 묻는 순서대로 돌려준다. 꼭 적을 것이 비었거나 묻지 않은 것이 있으면 막는다. */
    Map<String, JsonNode> tidy(Map<String, JsonNode> answers) {
        Set<String> unknown = new HashSet<>(answers.keySet());
        Map<String, JsonNode> tidied = new LinkedHashMap<>();
        questions()
                .forEach(question -> {
                    unknown.remove(question.key());
                    JsonNode answer = question.tidy(answers.get(question.key()));
                    if (answer != null) {
                        tidied.put(question.key(), answer);
                    } else if (question.required()) {
                        throw question.wrong("을(를) 적어 주세요.");
                    }
                });
        if (!unknown.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이 종류에서 묻지 않는 정보가 들어 있습니다.");
        }
        return tidied;
    }
}
