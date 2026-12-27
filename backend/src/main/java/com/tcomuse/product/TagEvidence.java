package com.tcomuse.product;

import java.util.List;
import java.util.Set;

/**
 * 권해도 되는 태그인지 본다.
 *
 * <p>'방수'가 틀리면 손님이 속지만 '출근용'은 틀려도 취향 차이다. 그래서 쓰임새만 근거 없이 권한다 (docs/adr.md #185).
 */
final class TagEvidence {

    // '아이용'과 '강아지용'은 쓰임새처럼 보여도 넣지 않는다. 틀리면 안전 인증이 없는 물건을 아이나 동물에게 쓴다.
    private static final Set<String> GUESSABLE =
            Set.of(
                    "평소용", "출근용", "사무용", "면접용", "하객용", "여행용", "등산용", "캠핑용", "운동용", "학생용", "선물용",
                    "커플용", "부모님용", "봄가을용", "여름용", "겨울용");

    private TagEvidence() {}

    static boolean mayGuess(String tag) {
        return GUESSABLE.contains(tag);
    }

    /**
     * @param written 기업이 적은 글
     */
    static boolean allows(TagSuggestion suggestion, List<String> written) {
        if (suggestion.isGuess()) {
            return mayGuess(suggestion.tag());
        }
        return !suggestion.evidence().isBlank()
                && written.stream().anyMatch(text -> text.contains(suggestion.evidence()));
    }
}
