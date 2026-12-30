package com.tcomuse.search;

import com.tcomuse.broadcast.BroadcastStatus;

/**
 * 손님의 말에 맞는 방송 하나.
 *
 * @param product 말에 맞는 상품. 제목이나 쇼호스트의 이름만 맞았으면 첫 상품이다
 */
record FoundBroadcast(
        long id,
        String title,
        BroadcastStatus status,
        long hostId,
        String hostNickname,
        Product product) {

    record Product(String name, String imageUrl, int price) {}
}
