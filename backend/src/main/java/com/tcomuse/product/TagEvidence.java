package com.tcomuse.product;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 권해도 되는 태그인지 본다. 언어 모델은 글에 없는 근거를 지어낼 수 있다.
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
     * @return 그대로 권할 것. 근거가 글에 없는 쓰임새는 짐작으로 바꾸고, 근거가 글에 없는 사실은 비운다
     */
    static Optional<TagSuggestion> check(TagSuggestion suggestion, List<String> written) {
        if (!suggestion.isGuess() && isIn(written, suggestion.evidence())) {
            return Optional.of(suggestion);
        }
        return mayGuess(suggestion.tag()) ? Optional.of(suggestion.asGuess()) : Optional.empty();
    }

    private static boolean isIn(List<String> written, String evidence) {
        String part = squeeze(evidence);
        return !part.isEmpty() && written.stream().anyMatch(text -> squeeze(text).contains(part));
    }

    // 언어 모델은 옮겨 적으며 띄어쓰기나 문장 부호를 조금 바꾼다.
    private static String squeeze(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
