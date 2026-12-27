package com.tcomuse.search;

import java.util.List;
import java.util.UUID;

/**
 * 검색 결과.
 *
 * @param live 크게 틀 방송. 없으면 {@code null}이다
 */
record SearchResponse(UUID id, Match match, Live live, List<Product> products) {

    enum Match {
        EXACT,
        /** 똑같은 것은 없어 비슷한 것을 준다. 화면은 비슷한 것이라고 먼저 알린다. */
        SIMILAR,
        NONE
    }

    /** {@code playbackUrl}은 영상 없이 켠 방송이면 {@code null}이다. */
    record Live(
            long broadcastId,
            String title,
            String hostNickname,
            String playbackUrl,
            Product product) {}

    /**
     * @param similar 찾는 것과 똑같지는 않은 상품. {@code EXACT}여도 맞는 상품 뒤에 섞여 올 수 있다
     * @param broadcastId 이 상품을 파는 방송 중인 방송. 없으면 {@code null}이다
     */
    record Product(
            long id,
            String name,
            String imageUrl,
            int price,
            boolean soldOut,
            boolean similar,
            String reason,
            Long broadcastId) {}
}
