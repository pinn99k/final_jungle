package com.tcomuse.search;

import java.util.List;

/**
 * 문장에서 알아들은 것.
 *
 * @param kinds 찾는 종류. "신발"처럼 여럿일 수 있고, 알아듣지 못했으면 비어 있다
 * @param likelyKinds 겹치는 말("쿠션")에서 함께 쓴 말로 고른 종류. 다른 뜻을 지우지 않고 앞에 놓는 데만 쓴다
 * @param narrow 그 종류의 일부만 찾을 때 그것을 가리키는 말들. "감귤"이면 "귤"과 "감귤"이다
 * @param hints 앞에 온 다른 종류의 말. "니트 원피스"의 "니트"
 * @param unknown 알아듣지 못한 말
 * @param phrase 뜻을 비교할 글. 가격과 색, 뺄 것을 뗀 문장이다
 */
record Understood(
        List<Long> kinds,
        List<Long> likelyKinds,
        List<String> narrow,
        List<String> colors,
        List<String> notColors,
        List<String> tags,
        List<String> notTags,
        List<String> hints,
        List<String> names,
        List<String> unknown,
        Price price,
        String phrase) {

    /** 이름에서 찾은 말을 알아들은 것으로 옮긴다. */
    Understood withNames(List<String> found) {
        List<String> left = unknown.stream().filter(word -> !found.contains(word)).toList();
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                colors,
                notColors,
                tags,
                notTags,
                hints,
                found,
                left,
                price,
                phrase);
    }

    Understood withNarrow(List<String> words) {
        return new Understood(
                kinds,
                likelyKinds,
                words,
                colors,
                notColors,
                tags,
                notTags,
                hints,
                names,
                unknown,
                price,
                phrase);
    }

    Understood withKinds(List<Long> similar) {
        return new Understood(
                similar, List.of(), List.of(), colors, notColors, tags, notTags, hints, names,
                unknown, price, phrase);
    }

    /** 색, 가격, 이름을 풀고 종류만 남긴다. 빼 달라고 한 것은 계속 뺀다. */
    Understood onlyKinds() {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                List.of(),
                notColors,
                tags,
                notTags,
                hints,
                List.of(),
                unknown,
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
