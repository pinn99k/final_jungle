package com.tcomuse.product;

import java.util.Collection;
import java.util.Set;

/**
 * 권해도 되는 태그인지 본다.
 *
 * <p>'방수'가 틀리면 손님이 속지만 '출근용'은 틀려도 취향 차이다. 그래서 쓰임새만 근거 없이 권한다 (docs/adr.md #185).
 */
final class TagEvidence {

    /** 틀리면 안전 인증이 없는 물건을 아이나 동물에게 쓴다. "어린이 손에 닿지 않게" 같은 주의 글이 많아서 이름에 적혀 있을 때만 권한다. */
    private static final Set<String> NAME_ONLY = Set.of("아이용", "강아지용", "고양이용");

    private static final Set<String> GUESSABLE =
            Set.of(
                    "데일리", "출근용", "사무용", "면접용", "하객룩", "여행용", "등산용", "캠핑용", "운동용", "학생용", "선물용",
                    "커플", "부모님선물", "간절기", "여름용", "겨울용", "가정용", "업소용", "휴대용", "차량용");

    /** 어디서 쓰는지만 말한다. "휴대용 선풍기"는 '여름용'이기도 해서 이것을 알아도 더 짐작한다. 다만 "차량용 청소기"에 '가정용'은 짐작하지 않는다. */
    private static final Set<String> ONLY_WHERE = Set.of("가정용", "업소용", "휴대용", "차량용");

    private static final Set<String> FOR_ADULTS = Set.of("출근용", "사무용", "면접용", "하객룩", "커플", "부모님선물");

    private TagEvidence() {}

    static boolean mayGuess(String tag) {
        return GUESSABLE.contains(tag);
    }

    /**
     * 이미 아는 태그와 함께 두어도 되는 짐작인지 본다. '등산용' 배낭에는 '출근용'을, 아이 원피스에는 '하객룩'을 짐작하지 않는다.
     *
     * @param known 기업이 달았거나 글에 적은 태그
     */
    static boolean fits(String guess, Collection<String> known) {
        boolean guessesWhere = ONLY_WHERE.contains(guess);
        boolean useKnown =
                known.stream()
                        .anyMatch(tag ->
                                mayGuess(tag) && (guessesWhere || !ONLY_WHERE.contains(tag)));
        boolean notForAdults = known.stream().anyMatch(NAME_ONLY::contains);
        return !useKnown && !(notForAdults && FOR_ADULTS.contains(guess));
    }

    static boolean allows(TagSuggestion suggestion, ProductText product) {
        if (suggestion.isGuess()) {
            return mayGuess(suggestion.tag());
        }
        if (suggestion.evidence().isBlank()) {
            return false;
        }
        return NAME_ONLY.contains(suggestion.tag())
                ? product.name() != null && product.name().contains(suggestion.evidence())
                : product.written().stream().anyMatch(text -> text.contains(suggestion.evidence()));
    }
}
