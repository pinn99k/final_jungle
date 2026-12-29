package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.List;

/**
 * 방송 화면에 보일 것.
 *
 * @param companyNickname 상품을 파는 기업
 * @param endsAt 저절로 끝날 때. 방송 중이 아니거나 시간 제한이 없으면 {@code null}이다
 * @param endReason 끝나지 않았으면 {@code null}이다
 * @param playbackUrl 지금 틀 영상의 주소. 방송 중이 아니거나 영상이 없으면 {@code null}이다
 * @param recorded 녹화하는 방송인가. 그래야 지난 설명 장면을 볼 수 있다
 * @param notice 마지막에 올린 공지. 없으면 {@code null}이다
 * @param current 지금 소개하는 상품. 아직 소개한 상품이 없으면 {@code null}이다
 * @param products 소개할 순서대로 온다
 * @param aiHosted AI가 진행하는 방송인가. 영상 자리에 AI 진행자가 나온다
 * @param hostLine AI 진행자가 지금 하는 말. 말하지 않으면 {@code null}이다
 * @param hostReplies AI 진행자가 이 방송의 채팅에 한 답. 오래된 것부터 온다
 */
record BroadcastResponse(
        long id,
        String title,
        BroadcastStatus status,
        String companyNickname,
        Instant startedAt,
        Instant endsAt,
        EndReason endReason,
        String playbackUrl,
        boolean recorded,
        BroadcastNotice notice,
        CurrentProduct current,
        List<BroadcastProduct> products,
        boolean aiHosted,
        HostLine hostLine,
        List<HostReply> hostReplies) {

    static BroadcastResponse from(
            Broadcast broadcast,
            String companyNickname,
            Instant endsAt,
            String playbackUrl,
            boolean recorded,
            CurrentProduct current,
            List<BroadcastProduct> products,
            boolean aiHosted,
            HostLine hostLine,
            List<HostReply> hostReplies) {
        return new BroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                companyNickname,
                broadcast.getStartedAt(),
                endsAt,
                broadcast.getEndReason(),
                playbackUrl,
                recorded,
                broadcast.getNotice(),
                current,
                products,
                aiHosted,
                hostLine,
                hostReplies);
    }
}
