package com.tcomuse.product;

/**
 * 권하는 태그 하나.
 *
 * @param evidence 상품 글에서 근거가 된 부분. 근거 없이 짐작한 것이면 {@code null}이고, 화면은 '추천'이라고 구분해 보인다
 */
record TagSuggestion(String tag, String evidence) {

    boolean isGuess() {
        return evidence == null;
    }

    TagSuggestion asGuess() {
        return new TagSuggestion(tag, null);
    }
}
