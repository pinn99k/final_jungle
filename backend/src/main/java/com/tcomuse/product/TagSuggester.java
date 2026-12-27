package com.tcomuse.product;

import java.util.List;

/** 상품 글을 읽고 태그를 권한다. 권할 것이 없거나 지금 쓸 수 없으면 빈 목록을 준다. 예외를 던지지 않는다. */
interface TagSuggester {

    List<TagSuggestion> suggest(ProductText product);
}
