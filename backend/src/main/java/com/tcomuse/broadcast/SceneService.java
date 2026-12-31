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
    Scene find(long id, long productId, Long atMs) {
        Found found = search(id, productId, atMs);
        return new Scene(
                productId,
                found.introduced().offsetMs(),
                "/api/broadcasts/%d/scenes/%d/playlist.m3u8".formatted(id, productId)
                        + (atMs == null ? "" : "?atMs=" + atMs));
    }

    String playlist(long id, long productId, Long atMs) {
        return search(id, productId, atMs).playlist().text();
    }

    private Found search(long id, long productId, Long atMs) {
        Broadcast broadcast =
                broadcasts
                        .findById(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        if (atMs == null) {
            broadcast.requireLive();
        } else if (!broadcast.publicReplayAt(Instant.now())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "다시보기가 없는 방송입니다.");
        }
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
        ScenePlaylist playlist =
                ScenePlaylist.forBroadcast(
                                read(id, channelArn),
                                broadcast.getStartedAt(),
                                broadcast.getEndedAt())
                        .cut(introduced.startedAt(), introduced.endedAt());
        // 녹화 목록을 기다리는 동안 삭제됐다면 영상 조각 주소를 새로 주지 않는다.
        if (broadcast.getStatus() == BroadcastStatus.ENDED
                && broadcasts.existsByIdAndReplayDeletedAtIsNotNull(id)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "다시보기가 없는 방송입니다.");
        }
        Duration needed = introduced.endedAt() == null ? SHORTEST : Duration.ofMillis(1);
        if (playlist.length().compareTo(needed) < 0
                || (atMs != null && !playlist.contains(introduced.startedAt()))) {
            throw new BusinessException(ErrorCode.SCENE_NOT_READY);
        }
        return new Found(introduced, playlist);
    }

    /** 요청한 시각이 이 방송의 이 상품에 공개된 항목인지 재생 목록을 받을 때도 다시 확인한다. */
    private Introduced selected(Broadcast broadcast, long productId, long atMs) {
        Instant start = broadcast.getStartedAt();
        List<CurrentProduct> history = products.introductions(broadcast.getId());
        for (CurrentProduct item : history) {
            if (item.productId() == productId && item.offsetMs() == atMs) {
                Instant end =
                        item.endedMs() == null
                                ? broadcast.getEndedAt()
                                : start.plusMillis(item.endedMs());
                return new Introduced(start.plusMillis(atMs), atMs, end);
            }
        }
        // AI 판정 전부터 설명한 상품은 판매 이력보다 발화가 앞선다. 저장된 시각만 허용한다.
        if (timelines.hasMark(broadcast.getId(), productId, atMs)) {
            Instant end = broadcast.getEndedAt();
            for (CurrentProduct item : history) {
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
        throw new BusinessException(ErrorCode.NOT_INTRODUCED);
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
