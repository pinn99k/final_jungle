package com.tcomuse.search;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tcomuse.search.ProductSearchQuery.Hit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 문장에서 알아들은 것.
 *
 * @param kinds 찾는 종류. "신발"처럼 여럿일 수 있고, 알아듣지 못했으면 비어 있다
 * @param likelyKinds 겹치는 말("쿠션")에서 함께 쓴 말로 고른 종류. 다른 뜻을 지우지 않고 앞에 놓는 데만 쓴다
 * @param narrow 그 종류의 일부만 찾을 때 그것을 가리키는 말들. "감귤"이면 "귤"과 "감귤"이다
 * @param wholeKinds {@code narrow}가 있어도 모두 찾는 종류. "롱패딩" 뒤에 "코트"를 더 찾으면 코트다
 * @param manyNarrow {@code narrow}가 뜻이 다른 말 여럿인지. "딸기" 뒤에 "사과"를 더 찾으면 상품마다 맞는 말이 다르다
 * @param kindWords 종류를 가리킨 말을 손님이 띄어 쓴 대로 나눈 것. 종류를 고르지 않은 상품을 이름으로 찾는다
 * @param tagWords 태그마다 같은 뜻의 말들. 빼 달라고 한 태그도 들어 있다
 * @param fronts 종류 바로 앞에 붙은 다른 종류의 말. "노트북 가방"의 "노트북"이다. 상품의 이름이나 태그에 없으면 맞는 것이 아니다
 * @param hints 그 밖에 나온 종류의 말. "니트에 받쳐 입을 셔츠"의 "니트"이고, 순서에만 쓴다
 * @param unknown 알아듣지 못한 말. 남아 있으면 찾은 것을 믿지 않는다
 * @param ignored 알아듣지 못했지만 종류를 꾸미기만 해서("생활 패딩") 없는 셈 치고 찾는 말. 손님에게 알린다
 * @param specs 찾는 크기와 무게
 * @param not 빼 달라고 한 것. 같은 태그가 찾는 태그에도 있을 수 있다
 * @param opposite 찾는 것의 반대. 빼지는 않고 맨 뒤에 둔다
 */
record Understood(
        List<Long> kinds,
        List<Long> likelyKinds,
        List<String> narrow,
        List<Long> wholeKinds,
        @JsonIgnore boolean manyNarrow,
        List<String> kindWords,
        List<String> colors,
        List<String> tags,
        @JsonIgnore Map<String, TagWords> tagWords,
        List<Front> fronts,
        List<String> hints,
        List<String> names,
        List<String> unknown,
        List<String> ignored,
        Not not,
        @JsonIgnore Opposite opposite,
        Price price,
        Specs specs) {

    /**
     * 상품 정보에서 숫자나 재고로 견주는 것.
     *
     * @param sizes 찾는 크기. 여럿이면 하나만 맞아도 된다
     * @param color 옵션의 색이 찾는 색인지 보는 말
     * @param amount 찾는 무게나 부피. 적지 않았으면 {@code null}이다
     */
    record Specs(List<String> sizes, @JsonIgnore ColorWords color, Amount amount) {

        static final Specs NONE = new Specs(List.of(), ColorWords.NONE, null);
    }

    /**
     * 옵션의 색은 기업이 적은 그대로("다크차콜")라, 색을 뜻하는 말로 끝나는지 본다.
     *
     * @param words 찾는 색의 LIKE 식들. 색을 찾지 않으면 비어 있다
     * @param others 찾는 색의 말로 끝나지만 다른 색인 것의 LIKE 식들
     */
    record ColorWords(List<String> words, List<String> others) {

        static final ColorWords NONE = new ColorWords(List.of(), List.of());
    }

    /**
     * @param same 손님이 쓴 말과 뜻이 같은 말들. 손님이 쓴 말이 맨 앞이다
     * @param longer 이 말을 품었지만 다른 종류인 말들. "셔츠"의 "티셔츠"이고, 여기에 든 것은 세지 않는다
     * @param answers 이 말에 맞는 상품 정보의 답. JSON 글이다
     */
    record Front(
            List<String> same, @JsonIgnore List<String> longer, @JsonIgnore List<String> answers) {}

    /**
     * @param onTag 기업이 태그로 달았으면 맞는 말들
     * @param inName 상품 이름에 낱말로 있으면 맞는 말들. 이름에서는 다른 뜻일 때가 많은 말은 빠져 있다
     * @param answers 기업이 상품 정보에 이렇게 답했으면 맞는 것. JSON 글이다
     */
    record TagWords(Set<String> onTag, List<String> inName, List<String> answers) {

        /** 태그의 이름 하나만 든 채로 시작한다. 사전에 없거나 끈 말이어도 똑같이 단 상품은 맞다. */
        static TagWords only(String tag) {
            return new TagWords(
                    new LinkedHashSet<>(List.of(tag)), new ArrayList<>(), new ArrayList<>());
        }
    }

    /**
     * @param narrow 이름이나 태그에 있으면 뺄 말. "딸기 말고 과일"의 "딸기", "후드 없는 패딩"의 "후드"
     * @param unknown 빼 달라고 했지만 알아듣지 못한 말. "270 말고"의 270을 찾는 크기로 읽지 않는다
     * @param price 빼 달라고 한 가격대. "5만원대 말고"이고, 없으면 {@link Price#ANY}다
     * @param allergens 먹으면 안 되는 재료. 하나라도 있으면 맞는 상품이라고 하지 않는다. 적지 않은 것까지 없다고는 할 수 없다
     */
    record Not(
            List<Long> kinds,
            List<String> narrow,
            List<String> colors,
            List<String> tags,
            List<String> unknown,
            Price price,
            @JsonIgnore List<Allergen> allergens) {}

    /**
     * @param narrow 찾는 종류의 일부와 반대인 말들. "롱패딩"이면 "숏패딩"이다
     * @param tags 찾는 태그마다 반대인 태그. "두꺼운"이면 "얇은"이다
     */
    record Opposite(List<String> narrow, Map<String, String> tags) {

        static final Opposite NONE = new Opposite(List.of(), Map.of());
    }

    /**
     * 모르는 말 가운데 상품에서 찾은 것을 알아들은 것으로 옮기고, 꾸미기만 하는 말은 알리기만 할 것으로 남긴다.
     *
     * @param found 모르는 말마다, 상품의 이름이나 태그에 적혀 있는 말
     * @param cut 그 말을 잘못 잘라 읽은 색과 태그
     */
    Understood withNames(Map<String, String> found, Set<String> cut) {
        List<String> skipped = ignored.stream().filter(word -> !found.containsKey(word)).toList();
        List<String> left =
                unknown.stream()
                        .filter(word -> !found.containsKey(word) && !skipped.contains(word))
                        .toList();
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors.stream().filter(color -> !cut.contains(color)).toList(),
                tags.stream().filter(tag -> !cut.contains(tag)).toList(),
                tagWords,
                fronts,
                hints,
                found.values().stream().distinct().toList(),
                left,
                skipped,
                not,
                opposite,
                price,
                specs);
    }

    /** 종류의 일부를 가리키는 말을 뜻이 같은 말들로 늘린다. */
    Understood withNarrow(List<String> words, List<String> notWords) {
        return new Understood(
                kinds,
                likelyKinds,
                words,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                new Not(
                        not.kinds(),
                        notWords,
                        not.colors(),
                        not.tags(),
                        not.unknown(),
                        not.price(),
                        not.allergens()),
                opposite,
                price,
                specs);
    }

    /** 앞말에 뜻이 같은 말과 헷갈리는 말을 채운다. */
    Understood withFronts(List<Front> words) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                tagWords,
                words,
                hints,
                names,
                unknown,
                ignored,
                not,
                opposite,
                price,
                specs);
    }

    /** 태그마다 같은 뜻의 말을 채운다. */
    Understood withTagWords(Map<String, TagWords> words) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                words,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                not,
                opposite,
                price,
                specs);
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
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags.stream().filter(tag -> !not.tags().contains(tag)).toList(),
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                new Not(
                        not.kinds(),
                        not.narrow(),
                        not.colors(),
                        notTags,
                        not.unknown(),
                        not.price(),
                        not.allergens()),
                opposite,
                price,
                specs);
    }

    Understood withOpposite(Opposite found) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                not,
                found,
                price,
                specs);
    }

    List<String> allTags() {
        return Stream.of(tags, not.tags(), opposite.tags().values())
                .flatMap(Collection::stream)
                .toList();
    }

    /** 종류의 일부를 가리키는 말 모두. 빼 달라는 것과 반대인 것도 든다. */
    List<String> allNarrow() {
        return Stream.of(narrow, not.narrow(), opposite.narrow())
                .flatMap(Collection::stream)
                .toList();
    }

    TagWords wordsOf(String tag) {
        return tagWords.getOrDefault(tag, TagWords.only(tag));
    }

    /** 찾는 태그를 하나라도 달았거나 이름에 적은 상품인지. */
    boolean hasAnyTag(Hit product) {
        return tags.stream()
                .anyMatch(tag -> onTag(tag, product) || inName(tag, product).isPresent());
    }

    /** 기업이 그 태그나 같은 뜻의 말을 태그로 달았거나 상품 정보에 그렇게 답했는지. */
    boolean onTag(String tag, Hit product) {
        return product.answered().contains(tag)
                || product.tags().stream().anyMatch(wordsOf(tag).onTag()::contains);
    }

    /** 상품 이름에 적힌 말 가운데 그 태그를 뜻하는 것. */
    Optional<String> inName(String tag, Hit product) {
        return wordsOf(tag).inName().stream()
                .flatMap(word -> Stream.concat(Stream.of(List.of(word)), spaced(word).stream()))
                .filter(product.nameWords()::containsAll)
                .map(parts -> String.join("", parts))
                .findFirst();
    }

    /**
     * '높이조절'을 이름에 "높이 조절"로 띄어 쓸 수 있는 자리마다 나눈 것. "여름 용"처럼 끝의 한 글자는 떼지 않는다.
     *
     * <p>'마이크달린'은 이름에 "이어폰 마이크"나 "마이크 내장"으로 적으니 '마이크'만 본다.
     */
    static List<List<String>> spaced(String word) {
        return IntStream.rangeClosed(1, word.length() - 2)
                .mapToObj(at -> List.of(word.substring(0, at), word.substring(at)))
                .map(parts ->
                        parts.getLast().equals(SentenceParser.ATTACHED)
                                ? parts.subList(0, 1)
                                : parts)
                .toList();
    }

    /** 모르는 말 가운데 크기로 읽은 것을 옮긴다. 크기인데 파는 상품이 없는 말은 없는 셈 치지 않는다. */
    Understood withSizes(List<String> sizes, List<String> left) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                tagWords,
                fronts,
                hints,
                names,
                left,
                ignored.stream()
                        .filter(word -> left.contains(word) && !Sizes.isSize(word))
                        .toList(),
                not,
                opposite,
                price,
                new Specs(sizes, specs.color(), specs.amount()));
    }

    Understood withColorWords(ColorWords words) {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                not,
                opposite,
                price,
                new Specs(specs.sizes(), words, specs.amount()));
    }

    /**
     * 찾은 뒤에 이어서 한 말을 더한다(R-112, docs/adr.md #353).
     *
     * <p>부딪히면 둘 다 남긴다. "검은색 운동화" 뒤에 "흰색"이면 두 색을 모두 찾는다. 빼 달라는 말과 가격만 나중 것을 따른다.
     *
     * @param said {@code kindWords}가 가리키는 종류. "한복"과 "정장"을 찾다가 "검은색"을 더하면 "검은색 한복"으로 읽지만, 한복만 남기지
     *     않는다
     */
    Understood and(Understood more, List<Long> said) {
        List<Long> left = without(kinds, more.not.kinds());
        // 앞의 종류를 다시 말한 것은 더한 것이 아니다. "신발"에서 뺀 운동화를 되살리지 않는다.
        List<Long> added = more.kinds.equals(said) && !left.isEmpty() ? List.of() : more.kinds;
        List<Long> allKinds = narrower(left, added);
        List<String> allNarrow = union(without(narrow, more.not.narrow()), more.narrow);
        // "롱패딩" 뒤에 "코트"이면 롱패딩과 모든 코트를 찾는다.
        List<Long> notWhole =
                union(
                        narrow.isEmpty() ? List.of() : without(kinds, wholeKinds),
                        more.narrow.isEmpty() ? List.of() : more.kinds);
        // "코트" 뒤에 "코트 말고"이면 종류를 고르지 않은 상품도 이름의 "코트"로 찾지 않는다.
        // "신발" 뒤에 "운동화 말고"이면 아직 신발이다. "딸기" 뒤에 "딸기 말고"이면 다음 말에 딸기를 붙여 읽지 않는다.
        boolean keepsWords =
                !kindWords.isEmpty()
                        && left.stream().anyMatch(said::contains)
                        && without(narrow, more.not.narrow()).equals(narrow);
        Price notPrice = more.not.price().equals(Price.ANY) ? not.price() : more.not.price();
        return new Understood(
                allKinds,
                more.likelyKinds.isEmpty() ? likelyKinds : more.likelyKinds,
                allNarrow,
                allNarrow.isEmpty() ? List.of() : without(allKinds, notWhole),
                allNarrow.size() > 1,
                keepsWords ? kindWords : more.kindWords,
                union(without(colors, more.not.colors()), more.colors),
                union(without(tags, more.not.tags()), more.tags),
                tagWords,
                union(fronts, more.fronts),
                union(hints, more.hints),
                union(names, more.names),
                union(unknown, more.unknown),
                union(ignored, more.ignored),
                new Not(
                        union(without(not.kinds(), added), more.not.kinds()),
                        union(without(not.narrow(), more.narrow), more.not.narrow()),
                        union(without(not.colors(), more.colors), more.not.colors()),
                        union(without(not.tags(), more.tags), more.not.tags()),
                        union(not.unknown(), more.not.unknown()),
                        // "5만원 말고" 뒤에 "4만원대"이면 뺀 가격대(4만~6만원)는 잊는다.
                        notPrice.contains(more.price) ? Price.ANY : notPrice,
                        union(not.allergens(), more.not.allergens())),
                opposite,
                (more.not.price().contains(price) ? Price.ANY : price).and(more.price),
                more.specs.amount() == null ? specs : more.specs);
    }

    /** "신발" 뒤에 "운동화"처럼 한쪽이 다른 쪽에 들어 있으면 좁은 쪽이고, 아니면 둘 다다. */
    private static List<Long> narrower(List<Long> kinds, List<Long> more) {
        if (kinds.isEmpty() || !more.isEmpty() && kinds.containsAll(more)) {
            return more;
        }
        return more.containsAll(kinds) ? kinds : union(kinds, more);
    }

    private static <T> List<T> union(List<T> some, List<T> others) {
        return Stream.concat(some.stream(), others.stream()).distinct().toList();
    }

    private static <T> List<T> without(List<T> some, List<T> others) {
        return some.stream().filter(each -> !others.contains(each)).toList();
    }

    /** 종류를 나중에 말한 것으로 바꾼다. 색, 태그, 가격은 그대로다. */
    Understood withKindOf(Understood more) {
        return new Understood(
                more.kinds,
                more.likelyKinds,
                more.narrow,
                more.wholeKinds,
                more.manyNarrow,
                more.kindWords,
                colors,
                tags,
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                not,
                opposite,
                price,
                specs);
    }

    /** 가격만 푼다. 가격은 상품에만 거는 조건이라 방송을 찾을 때는 보지 않는다(R-109). */
    Understood withoutPrice() {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                colors,
                tags,
                tagWords,
                fronts,
                hints,
                names,
                unknown,
                ignored,
                new Not(
                        not.kinds(),
                        not.narrow(),
                        not.colors(),
                        not.tags(),
                        not.unknown(),
                        Price.ANY,
                        not.allergens()),
                opposite,
                Price.ANY,
                specs);
    }

    /** 색, 가격, 크기, 이름을 풀고 종류만 남긴다. 빼 달라고 한 것은 계속 뺀다. */
    Understood onlyKinds() {
        return new Understood(
                kinds,
                likelyKinds,
                narrow,
                wholeKinds,
                manyNarrow,
                kindWords,
                List.of(),
                tags,
                tagWords,
                fronts,
                hints,
                List.of(),
                unknown,
                ignored,
                not,
                opposite,
                Price.ANY,
                Specs.NONE);
    }

    /** 종류 대신 이름이나 태그에 이 말이 있는 상품만 찾는다. 빼 달라고 한 것은 계속 뺀다. */
    Understood onlyNames(List<String> names) {
        return new Understood(
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                false,
                List.of(),
                List.of(),
                List.of(),
                tagWords,
                List.of(),
                List.of(),
                names,
                unknown,
                List.of(),
                not,
                Opposite.NONE,
                Price.ANY,
                Specs.NONE);
    }

    /** {@link #onlyKinds}가 푸는 것이 있는지. */
    boolean canLoosen() {
        return !colors.isEmpty()
                || !names.isEmpty()
                || !specs.sizes().isEmpty()
                || specs.amount() != null
                || !price.equals(Price.ANY);
    }

    /** 종류와 태그 말고는 바란 것이 없는지. 태그는 맞지 않아도 거르지 않는다. */
    boolean onlyKind() {
        return colors.isEmpty()
                && names.isEmpty()
                && specs.sizes().isEmpty()
                && specs.amount() == null
                && price.equals(Price.ANY)
                && not.price().equals(Price.ANY)
                && Stream.of(not.kinds(), not.narrow(), not.colors(), not.tags())
                        .allMatch(List::isEmpty);
    }

    boolean isEmpty() {
        return kinds.isEmpty()
                && colors.isEmpty()
                && tags.isEmpty()
                && names.isEmpty()
                && specs.amount() == null
                && price.equals(Price.ANY);
    }
}
