package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Question;
import java.time.Instant;
import java.util.List;

/**
 * 맡긴 방송 하나.
 *
 * @param startsFrom 고를 수 있는 가장 이른 시작 시각. 지금보다 앞이면 지금부터 고른다
 * @param late AI가 답하지 않아 다시 시키고 있다
 * @param questions AI가 아직 상품을 읽는 중이면 {@code null}이다
 * @param script AI가 아직 쓰는 중이면 {@code null}이다
 * @param products 소개할 순서대로 온다. 예시 말의 {@code {가격}} 자리에는 여기의 가격이 들어간다
 */
record AiBroadcastResponse(
        long id,
        String title,
        BroadcastStatus status,
        AiBroadcast.Step step,
        Instant startsAt,
        Instant startsFrom,
        boolean late,
        List<Question> questions,
        AiScript script,
        List<Product> products) {

    record Product(long id, String name, String imageUrl, int price) {}

    static AiBroadcastResponse of(
            Broadcast broadcast, AiBroadcast ai, Instant startsFrom, List<Product> products) {
        return new AiBroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                ai.step(),
                ai.startsAt(),
                startsFrom,
                ai.failedTries() > 0,
                ai.questions(),
                ai.script(),
                products);
    }
}
