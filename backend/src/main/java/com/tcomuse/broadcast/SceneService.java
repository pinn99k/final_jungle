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
 * 방송 중에 지난 설명 장면을 찾는다(R-201).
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

    SceneService(
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            BroadcastVideoStore videos,
            Recordings recordings) {
        this.broadcasts = broadcasts;
        this.products = products;
        this.videos = videos;
        this.recordings = recordings;
    }

    /** 볼 수 없으면 까닭을 알린다. 화면이 빈 영상을 열지 않게 여기서 먼저 확인한다. */
    Scene find(long id, long productId) {
        Found found = search(id, productId);
        return new Scene(
                productId,
                found.introduced().offsetMs(),
                "/api/broadcasts/%d/scenes/%d/playlist.m3u8".formatted(id, productId));
    }

    String playlist(long id, long productId) {
        return search(id, productId).playlist().text();
    }

    private Found search(long id, long productId) {
        Broadcast broadcast =
                broadcasts
                        .findById(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        broadcast.requireLive();
        if (!products.contains(id, productId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 방송에 없는 상품입니다.");
        }
        Introduced introduced =
                products.findIntroduced(id, productId, Instant.now())
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_INTRODUCED));
        String channelArn =
                videos.find(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.SCENE_NOT_READY))
                        .arn();
        ScenePlaylist playlist =
                ScenePlaylist.cut(
                        read(id, channelArn), introduced.startedAt(), introduced.endedAt());
        Duration needed = introduced.endedAt() == null ? SHORTEST : Duration.ofMillis(1);
        if (playlist.length().compareTo(needed) < 0) {
            throw new BusinessException(ErrorCode.SCENE_NOT_READY);
        }
        return new Found(introduced, playlist);
    }

    private List<Recordings.Recording> read(long id, String channelArn) {
        try {
            return recordings.findAll(channelArn);
        } catch (RuntimeException e) {
            log.error("녹화 읽기 실패: broadcastId={}", id, e);
            throw new BusinessException(ErrorCode.VIDEO_UNAVAILABLE);
        }
    }
}
