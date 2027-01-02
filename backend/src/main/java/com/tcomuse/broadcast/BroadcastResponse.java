package com.tcomuse.broadcast;

import java.time.Instant;
import java.util.List;

/**
 * 방송 화면에 보일 것.
 *
 * @param trial 시험 방송. 켠 사람에게만 보이고 살 수 없다
 * @param companyNickname 상품을 파는 기업
 * @param endsAt 저절로 끝날 때. 방송 중이 아니거나 시간 제한이 없으면 {@code null}이다
 * @param endReason 끝나지 않았으면 {@code null}이다
 * @param playbackUrl 지금 틀 영상의 주소. 방송 중이 아니거나 영상이 없으면 {@code null}이다
 * @param recorded 녹화하는 방송인가. 그래야 지난 설명 장면을 볼 수 있다
 * @param speechToText 서버와 운영자가 모두 음성 감지를 켰는가
 * @param sound 위험한 말이 나와 소리가 꺼져 있는가
 * @param notice 마지막에 올린 공지. 없으면 {@code null}이다
 * @param current 지금 소개하는 상품. 아직 소개한 상품이 없으면 {@code null}이다
 * @param products 소개할 순서대로 온다
 * @param host AI 진행자가 지금 하는 말. 사람이 진행하는 방송이면 {@code null}이다
 */
record BroadcastResponse(
        long id,
        String title,
        BroadcastStatus status,
        boolean aiHosted,
        boolean trial,
        String companyNickname,
        Long companyId,
        Long hostId,
        String hostNickname,
        Instant startedAt,
        Instant endsAt,
        EndReason endReason,
        String playbackUrl,
        boolean recorded,
        boolean speechToText,
        SpeechWarnings.Sound sound,
        BroadcastNotice notice,
        CurrentProduct current,
        List<BroadcastProduct> products,
        AiHostStage.Scene host) {

    static BroadcastResponse from(
            Broadcast broadcast,
            BroadcastProductStore.Participants people,
            Instant endsAt,
            String playbackUrl,
            boolean recorded,
            boolean speechToText,
            SpeechWarnings.Sound sound,
            CurrentProduct current,
            List<BroadcastProduct> products,
            AiHostStage.Scene host) {
        boolean visible =
                broadcast.getStatus() == BroadcastStatus.LIVE
                        || (recorded
                                && people.hasVideo()
                                && broadcast.publicReplayAt(Instant.now()));
        return new BroadcastResponse(
                broadcast.getId(),
                broadcast.getTitle(),
                broadcast.getStatus(),
                broadcast.isAiHosted(),
                broadcast.isTrial(),
                people.companyNickname(),
                visible ? people.companyId() : null,
                visible ? people.hostId() : null,
                visible ? people.hostNickname() : null,
                broadcast.getStartedAt(),
                endsAt,
                broadcast.getEndReason(),
                playbackUrl,
                recorded,
                speechToText,
                sound,
                broadcast.getNotice(),
                current,
                products,
                host);
    }
}
