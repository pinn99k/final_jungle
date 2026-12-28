package com.tcomuse.search;

import java.util.List;
import java.util.UUID;

/**
 * 검색 결과.
 *
 * @param id 이 검색의 번호. 이어서 본 것이면 {@code null}이다
 * @param live 크게 틀 방송. 없으면 {@code null}이다
 * @param next 이어서 볼 때 {@code after}로 보낼 자리. 더 없으면 {@code null}이다
 */
record SearchResponse(UUID id, Match match, Live live, List<Product> products, String next) {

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
     * @param soldOut 손님이 색이나 크기를 말했으면 그 색과 크기가 품절인지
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
