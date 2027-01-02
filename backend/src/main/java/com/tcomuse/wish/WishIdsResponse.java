package com.tcomuse.wish;

import java.util.List;

/** 내가 찜한 상품 번호 목록. 상품 카드와 상세의 하트 표시에 쓴다. */
record WishIdsResponse(List<Long> productIds) {}
