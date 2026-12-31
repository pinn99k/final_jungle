package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 한 종류의 상품을 올릴 때 더 묻는 것.
 *
 * @param basis 알려야 한다고 정한 법의 이름
 * @param automaticApproval 자동 검수를 통과하면 바로 공개할 수 있는 종류인지 여부
 * @param color 색으로 나눠 팔 수 있는 종류에 묻는 것. 아니면 {@code null}이다. 답은 {@link ProductOption}에 담는다
 * @param sizes 크기로 나눠 팔 수 있는 종류에서 눌러 고를 크기. 아니면 {@code null}이다. 여기에 없는 크기도 적을 수 있다
 * @param features 손님이 자주 묻는 것. 비워도 된다
 * @param notices 법으로 알려야 하는 것
 * @param originIn 원산지를 다른 것과 함께 적는 {@code notices}의 질문({@link ProductQuestion#key}). 원산지를 따로 묻거나 알릴
 *     것이 없으면 {@code null}이다
 * @param notBothNone 함께 {@link ProductQuestion#NOTHING}일 수 없는 질문의 짝
 */
record ProductForm(
        String name,
        String basis,
        boolean automaticApproval,
        ProductQuestion color,
        List<String> sizes,
        List<ProductQuestion> features,
        List<ProductQuestion> notices,
        @JsonIgnore String originIn,
        @JsonIgnore List<List<String>> notBothNone) {

    Stream<ProductQuestion> questions() {
        return Stream.concat(features.stream(), notices.stream());
    }

    /** 조합마다 나눈 것이 제각각이면 손님이 고를 수 없는 조합이 생긴다. */
    void requireOptions(List<ProductOption> options) {
        boolean byColor = options.stream().anyMatch(option -> option.color() != null);
        boolean bySize = options.stream().anyMatch(option -> option.size() != null);
        if (color != null && color.required() && !byColor) {
            throw color.wrong("을(를) 골라 주세요.");
        }
        boolean mixed =
                options.stream()
                        .anyMatch(option ->
                                (option.color() != null) != byColor
                                        || (option.size() != null) != bySize);
        long different =
                options.stream()
                        .map(option -> Arrays.asList(option.color(), option.size()))
                        .distinct()
                        .count();
        if (mixed
                || different < options.size()
                || byColor && color == null
                || bySize && sizes == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "색과 크기를 다시 확인해 주세요.");
        }
        if (options.stream().allMatch(option -> option.stock() == 0)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "재고를 1개 이상 적어 주세요.");
        }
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
        notBothNone.forEach(pair -> requireOne(pair, tidied));
        return tidied;
    }

    /** 살충제에 "의약외품이에요"와 "의약외품이 아니에요"를 함께 고르면 허가번호도 승인번호도 남지 않는다. */
    private void requireOne(List<String> pair, Map<String, JsonNode> answers) {
        if (pair.stream()
                .allMatch(key -> answers.get(key).asText().equals(ProductQuestion.NOTHING))) {
            String labels =
                    questions()
                            .filter(question -> pair.contains(question.key()))
                            .map(question -> "'%s'".formatted(question.label()))
                            .collect(Collectors.joining(", "));
            // 임시 안내 글
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, labels + " 가운데 하나는 꼭 적어 주세요.");
        }
    }
}
