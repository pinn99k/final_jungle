package com.tcomuse.broadcast;

/**
 * 지금 소개하는 상품.
 *
 * @param eventId 바꾼 기록의 번호. 나중에 바꾼 것일수록 커서, 화면이 늦게 온 소식을 가려낸다
 * @param offsetMs 소개를 시작한 방송 시각
 */
record CurrentProduct(long productId, long eventId, long offsetMs) {}
