package com.tcomuse.product;

/**
 * 상품 글에서 읽은 태그 하나.
 *
 * @param evidence 상품 글에서 근거가 된 부분
 */
record TagSuggestion(String tag, String evidence) {}
