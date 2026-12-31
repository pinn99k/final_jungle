package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastProductStore.Introduced;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 방송 중이거나 정상 종료한 방송의 지난 설명 장면을 찾는다(R-201, R-206, R-207).
 *
 * <p>S3를 읽는 동안 DB 연결을 잡고 있지 않게 트랜잭션을 걸지 않는다.
 */
@Service
class SceneService {

    private static final Logger log = LoggerFactory.getLogger(SceneService.class);

    /** 방금 소개를 시작해 이만큼도 녹화되지 않았으면 열지 않는다. 열자마자 끝나는 영상이 된다. */
    private static final Duration SHORTEST = Duration.ofSeconds(6);

    /** 소개를 시작한 방송 시각과 재생 목록의 주소. */
    record Scene(long productId, long offsetMs, String url) {}

    private record Found(Introduced introduced, ScenePlaylist playlist) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final BroadcastVideoStore videos;
    private final Recordings recordings;
    private final TimelineService timelines;

    SceneService(
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            BroadcastVideoStore videos,
            Recordings recordings,
            TimelineService timelines) {
        this.broadcasts = broadcasts;
        this.products = products;
        this.videos = videos;
        this.recordings = recordings;
        this.timelines = timelines;
    }

    /** 볼 수 없으면 까닭을 알린다. 화면이 빈 영상을 열지 않게 여기서 먼저 확인한다. */
    Scene find(long id, long productId, Long atMs, boolean admin) {
        Found found = search(id, productId, atMs, admin);
        return new Scene(
                productId,
                found.introduced().offsetMs(),
                "/api/broadcasts/%d/scenes/%d/playlist.m3u8".formatted(id, productId)
                        + (atMs == null ? "" : "?atMs=" + atMs));
    }

    String playlist(long id, long productId, Long atMs, boolean admin) {
        return search(id, productId, atMs, admin).playlist().text();
    }

    private Broadcast visible(long id, Long atMs, boolean admin) {
        Broadcast broadcast =
                broadcasts
                        .findById(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        if (atMs == null) {
            broadcast.requireLive();
        } else if (!broadcast.canReadReplay(Instant.now(), admin)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "다시보기가 없는 방송입니다.");
        }
        return broadcast;
    }

    private Found search(long id, long productId, Long atMs, boolean admin) {
        Broadcast broadcast = visible(id, atMs, admin);
        if (!products.contains(id, productId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        Introduced introduced =
                atMs == null
                        ? products.findIntroduced(id, productId, Instant.now())
                                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_INTRODUCED))
                        : selected(broadcast, productId, atMs);
        String channelArn =
                videos.recordingChannel(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.SCENE_NOT_READY));
        var recordings = read(id, channelArn);
        // 녹화를 기다리는 동안 강제 종료, 다시보기 삭제 또는 목차 교정·만료가 일어날 수 있다.
        if (!timelines.stillVisible(broadcast, admin)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "다시보기가 없는 방송입니다.");
        }
        if (atMs != null) requireMark(id, productId, atMs);
        ScenePlaylist playlist =
                ScenePlaylist.forBroadcast(
                                recordings, broadcast.getStartedAt(), broadcast.getEndedAt())
                        .cut(introduced.startedAt(), introduced.endedAt());
        Duration needed = introduced.endedAt() == null ? SHORTEST : Duration.ofMillis(1);
        if (playlist.length().compareTo(needed) < 0
                || (atMs != null && !playlist.contains(introduced.startedAt()))) {
            throw new BusinessException(ErrorCode.SCENE_NOT_READY);
        }
        return new Found(introduced, playlist);
    }

    private void requireMark(long id, long productId, long atMs) {
        if (!timelines.hasMark(id, productId, atMs))
            throw new BusinessException(ErrorCode.NOT_INTRODUCED);
    }

    private Introduced selected(Broadcast broadcast, long productId, long atMs) {
        requireMark(broadcast.getId(), productId, atMs);
        // 시작 지점은 저장된 목차로만 정한다. 실제 소개 이력은 장면의 끝을 찾을 때 쓴다.
        Instant start = broadcast.getStartedAt();
        Instant end = broadcast.getEndedAt();
        for (CurrentProduct item : products.introductions(broadcast.getId())) {
            if (item.offsetMs() > atMs && item.productId() != productId) {
                end = start.plusMillis(item.offsetMs());
                break;
            }
            if (item.productId() == productId
                    && (item.endedMs() == null || item.endedMs() > atMs)) {
                if (item.endedMs() != null) end = start.plusMillis(item.endedMs());
                break;
            }
        }
        return new Introduced(start.plusMillis(atMs), atMs, end);
    }

    private List<Recordings.Recording> read(long id, String channelArn) {
        try {
            return recordings.findAll(channelArn);
        } catch (RuntimeException e) {
            log.warn("녹화 읽기 실패 broadcastId={} type={}", id, e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.VIDEO_UNAVAILABLE);
        }
    }
}
