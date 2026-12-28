package com.tcomuse.search;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tcomuse.search.ProductSearchQuery.Hit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 문장에서 알아들은 것.
 *
 * @param kinds 찾는 종류. "신발"처럼 여럿일 수 있고, 알아듣지 못했으면 비어 있다
 * @param likelyKinds 겹치는 말("쿠션")에서 함께 쓴 말로 고른 종류. 다른 뜻을 지우지 않고 앞에 놓는 데만 쓴다
 * @param narrow 그 종류의 일부만 찾을 때 그것을 가리키는 말들. "감귤"이면 "귤"과 "감귤"이다
 * @param kindWords 종류를 가리킨 말을 손님이 띄어 쓴 대로 나눈 것. 종류를 고르지 않은 상품을 이름으로 찾는다
 * @param tagWords 태그마다 같은 뜻의 말들. 빼 달라고 한 태그도 들어 있다
 * @param fronts 종류 바로 앞에 붙은 다른 종류의 말. "노트북 가방"의 "노트북"이다. 상품의 이름이나 태그에 없으면 맞는 것이 아니다
 * @param hints 그 밖에 나온 종류의 말. "니트에 받쳐 입을 셔츠"의 "니트"이고, 순서에만 쓴다
 * @param unknown 알아듣지 못한 말
 * @param not 빼 달라고 한 것. 같은 태그가 찾는 태그에도 있을 수 있다
 * @param phrase 뜻을 비교할 글. 가격과 색, 뺄 것을 뗀 문장이다
 */
record Understood(
        List<Long> kinds,
        List<Long> likelyKinds,
        List<String> narrow,
        List<String> kindWords,
        List<String> colors,
        List<String> tags,
        @JsonIgnore Map<String, TagWords> tagWords,
        List<Front> fronts,
        List<String> hints,
        List<String> names,
        List<String> unknown,
        Not not,
        Price price,
        String phrase) {

    /**
     * @param same 손님이 쓴 말과 뜻이 같은 말들. 손님이 쓴 말이 맨 앞이다
     * @param longer 이 말을 품었지만 다른 종류인 말들. "셔츠"의 "티셔츠"이고, 여기에 든 것은 세지 않는다
     */
    record Front(List<String> same, @JsonIgnore List<String> longer) {}

    /**
     * @param onTag 기업이 태그로 달았으면 맞는 말들
     * @param inName 상품 이름에 낱말로 있으면 맞는 말들. 이름에서는 다른 뜻일 때가 많은 말은 빠져 있다
     */
    record TagWords(Set<String> onTag, List<String> inName) {

        /** 태그의 이름 하나만 든 채로 시작한다. 사전에 없거나 끈 말이어도 똑같이 단 상품은 맞다. */
        static TagWords only(String tag) {
            return new TagWords(new LinkedHashSet<>(List.of(tag)), new ArrayList<>());
        }
    }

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
                tagWords,
                fronts,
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
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                new Not(not.kinds(), notWords, not.colors(), not.tags()),
                price,
                phrase);
    }

    /** 앞말에 뜻이 같은 말과 헷갈리는 말을 채운다. */
    Understood withFronts(List<Front> words) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                kindWords,
                colors,
                tags,
                tagWords,
                words,
                hints,
                names,
                unknown,
                not,
                price,
                phrase);
    }

    /** 태그마다 같은 뜻의 말을 채운다. */
    Understood withTagWords(Map<String, TagWords> words) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                kindWords,
                colors,
                tags,
                words,
                fronts,
                hints,
                names,
                unknown,
                not,
                price,
                phrase);
    }

    /**
     * 찾는 것과 빼는 것에 함께 든 태그는 잊는다.
     *
     * <p>"봄 말고 가을 재킷"은 둘 다 '간절기'라 태그로는 가리지 못한다. 빼면 찾던 가을 재킷까지 사라진다.
     */
    Understood withoutConflicts() {
        List<String> notTags = not.tags().stream().filter(tag -> !tags.contains(tag)).toList();
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                kindWords,
                colors,
                tags.stream().filter(tag -> !not.tags().contains(tag)).toList(),
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                new Not(not.kinds(), not.narrow(), not.colors(), notTags),
                price,
                phrase);
    }

    List<String> allTags() {
        return Stream.concat(tags.stream(), not.tags().stream()).toList();
    }

    TagWords wordsOf(String tag) {
        return tagWords.getOrDefault(tag, TagWords.only(tag));
    }

    /** 찾는 태그를 하나라도 달았거나 이름에 적은 상품인지. */
    boolean hasAnyTag(Hit product) {
        return tags.stream()
                .anyMatch(tag -> onTag(tag, product) || inName(tag, product).isPresent());
    }

    /** 기업이 그 태그나 같은 뜻의 말을 태그로 달았는지. */
    boolean onTag(String tag, Hit product) {
        return product.tags().stream().anyMatch(wordsOf(tag).onTag()::contains);
    }

    /** 상품 이름에 적힌 말 가운데 그 태그를 뜻하는 것. */
    Optional<String> inName(String tag, Hit product) {
        return wordsOf(tag).inName().stream().filter(product.nameWords()::contains).findFirst();
    }

    /** 손님이 말한 종류가 아니라 비슷한 종류로 찾는다. */
    Understood withKinds(List<Long> similar, List<String> words) {
        return new Understood(
                similar, List.of(), words, List.of(), colors, tags, tagWords, fronts, hints, names,
                unknown, not, price, phrase);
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
                tagWords,
                fronts,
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
