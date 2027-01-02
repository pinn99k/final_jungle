package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastHostService.StartedNews;
import com.tcomuse.broadcast.VideoChannels.Channel;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 방송마다 영상 통로를 하나씩 만들고, 방송이 끝나면 지운다.
 *
 * <p>바깥 서비스를 부르는 동안 DB 연결을 잡고 있지 않게 트랜잭션을 걸지 않는다.
 */
@Service
class BroadcastVideoService {

    private static final Logger log = LoggerFactory.getLogger(BroadcastVideoService.class);

    /** 쇼호스트의 브라우저가 영상을 보낼 곳과 열쇠. */
    record Ingest(String endpoint, String streamKey) {

        // 로그에 실수로 찍혀도 열쇠가 남지 않게 한다.
        @Override
        public String toString() {
            return "Ingest[endpoint=" + endpoint + "]";
        }
    }

    private final BroadcastRepository broadcasts;
    private final BroadcastVideoStore videos;
    private final RealtimePublisher publisher;
    private final Optional<VideoChannels> channels;

    BroadcastVideoService(
            BroadcastRepository broadcasts,
            BroadcastVideoStore videos,
            RealtimePublisher publisher,
            Optional<VideoChannels> channels) {
        this.broadcasts = broadcasts;
        this.videos = videos;
        this.publisher = publisher;
        this.channels = channels;
    }

    /** 영상을 보내지 않는 서버이면 비어 있다. */
    Optional<Ingest> ingest(long id, long hostId) {
        Broadcast broadcast =
                broadcasts
                        .findByIdAndHostId(id, hostId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        if (broadcast.getStatus() == BroadcastStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "끝난 방송에는 영상을 보낼 수 없습니다.");
        }
        return channels.map(service -> {
            Channel channel = videos.find(id).orElseGet(() -> open(service, broadcast));
            String key = call("송출 키 읽기", id, () -> service.readStreamKey(channel.streamKeyArn()));
            return new Ingest(channel.ingestEndpoint(), key);
        });
    }

    private Channel open(VideoChannels service, Broadcast broadcast) {
        long id = broadcast.getId();
        Channel created = call("채널 만들기", id, () -> service.create(id));
        boolean added;
        try {
            added = videos.add(id, created);
        } catch (DataIntegrityViolationException e) {
            // 채널을 만드는 사이에 기업이 방송을 취소해 적을 곳이 없다. 두면 아무도 지우지 못한다.
            discard(service, id, created);
            throw new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
        }
        if (!added) {
            // 창 두 개에서 함께 눌렀다. 먼저 적힌 것을 쓰고 내가 만든 것은 지운다.
            discard(service, id, created);
            return videos.find(id)
                    .orElseThrow(() ->
                            new BusinessException(
                                    ErrorCode.INVALID_STATE, "끝난 방송에는 영상을 보낼 수 없습니다."));
        }
        // 채널을 만드는 사이에 켜지거나 끝났을 수 있어 다시 읽는다.
        Broadcast now = broadcasts.findById(id).orElseThrow();
        if (now.getStatus() == BroadcastStatus.LIVE) {
            // 영상 없이 켜 둔 방송이다. 이미 보고 있는 사람에게 주소를 알린다.
            publisher.toBroadcast(
                    new RealtimeMessage(
                            "BROADCAST_STARTED",
                            id,
                            new StartedNews(now.getStartedAt(), created.playbackUrl())));
        }
        return created;
    }

    /** 끝난 방송의 통로를 지운다. 지우지 못한 것은 다음 차례에 다시 한다. */
    void closeEnded() {
        channels.ifPresent(service ->
                videos.findToClose()
                        .forEach(video -> {
                            if (close(service, video.broadcastId(), video.channel())) {
                                videos.markClosed(video.broadcastId());
                            }
                        }));
    }

    private static void discard(VideoChannels service, long id, Channel channel) {
        if (!close(service, id, channel)) {
            log.warn("겹쳐 만든 영상 채널을 지우지 못함: broadcastId={}, arn={}", id, channel.arn());
        }
    }

    private static boolean close(VideoChannels service, long id, Channel channel) {
        try {
            return service.close(channel.arn(), channel.streamKeyArn());
        } catch (RuntimeException e) {
            log.warn("영상 채널을 지우지 못함: broadcastId={}", id, e);
            return false;
        }
    }

    private static <T> T call(String what, long id, Supplier<T> request) {
        try {
            return request.get();
        } catch (RuntimeException e) {
            log.error("영상 {} 실패: broadcastId={}", what, id, e);
            throw new BusinessException(ErrorCode.VIDEO_UNAVAILABLE);
        }
    }
}
