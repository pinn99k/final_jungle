package com.tcomuse.product;

import java.util.List;

/**
 * @param kindInName 이름이 고른 종류와 다른 종류로 읽힐 때 그 종류. 틀리게 읽을 수 있어 알려 주기만 한다
 */
record TagSuggestionResponse(List<TagSuggestion> tags, String kindInName) {}
