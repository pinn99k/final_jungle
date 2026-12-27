package com.tcomuse.search;

import java.util.List;

/**
 * 문장에서 알아들은 것.
 *
 * @param kinds 찾는 종류. "신발"처럼 여럿일 수 있고, 알아듣지 못했으면 비어 있다
 * @param likelyKinds 겹치는 말("쿠션")에서 함께 쓴 말로 고른 종류. 다른 뜻을 지우지 않고 앞에 놓는 데만 쓴다
 * @param narrow 그 종류의 일부만 찾을 때 그것을 가리키는 말들. "감귤"이면 "귤"과 "감귤"이다
 * @param kindWords 종류를 가리킨 말을 손님이 띄어 쓴 대로 나눈 것. 종류를 고르지 않은 상품을 이름으로 찾는다
 * @param hints 앞에 온 다른 종류의 말. "니트 원피스"의 "니트"
 * @param unknown 알아듣지 못한 말
 * @param not 빼 달라고 한 것
 * @param phrase 뜻을 비교할 글. 가격과 색, 뺄 것을 뗀 문장이다
 */
record Understood(
        List<Long> kinds,
        List<Long> likelyKinds,
        List<String> narrow,
        List<String> kindWords,
        List<String> colors,
        List<String> tags,
        List<String> hints,
        List<String> names,
        List<String> unknown,
        Not not,
        Price price,
        String phrase) {

    /**
     * @param narrow 이름이나 태그에 있으면 뺄 말. "딸기 말고 과일"의 "딸기", "후드 없는 패딩"의 "후드"
     */
    record Not(List<Long> kinds, List<String> narrow, List<String> colors, List<String> tags) {}

    /** 이름에서 찾은 말을 알아들은 것으로 옮긴다. */
    Understood withNames(List<String> found) {
        List<String> left = unknown.stream().filter(word -> !found.contains(word)).toList();
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                kindWords,
                colors,
                tags,
                hints,
                found,
                left,
                not,
                price,
                phrase);
    }

    /** 종류의 일부를 가리키는 말을 뜻이 같은 말들로 늘린다. */
    Understood withNarrow(List<String> words, List<String> notWords) {
        return new Understood(
                kinds,
                likelyKinds,
                words,
                kindWords,
                colors,
                tags,
                hints,
                names,
                unknown,
                new Not(not.kinds(), notWords, not.colors(), not.tags()),
                price,
                phrase);
    }

    /** 손님이 말한 종류가 아니라 비슷한 종류로 찾는다. */
    Understood withKinds(List<Long> similar, List<String> words) {
        return new Understood(
                similar, List.of(), words, List.of(), colors, tags, hints, names, unknown, not,
                price, phrase);
    }

    /** 색, 가격, 이름을 풀고 종류만 남긴다. 빼 달라고 한 것은 계속 뺀다. */
    Understood onlyKinds() {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                kindWords,
                List.of(),
                tags,
                hints,
                List.of(),
                unknown,
                not,
                Price.ANY,
                phrase);
    }

    boolean isEmpty() {
        return kinds.isEmpty()
                && colors.isEmpty()
                && tags.isEmpty()
                && names.isEmpty()
                && price.equals(Price.ANY);
    }
}
