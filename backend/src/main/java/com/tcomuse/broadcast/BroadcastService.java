package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.speech.SpeechSettings;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class BroadcastService {

    private final BroadcastRepository broadcasts;
    private final LiveBroadcastQuery liveBroadcasts;
    private final BroadcastVideoStore videos;
    private final BroadcastTimeLimit timeLimit;
    private final BroadcastProductStore products;
    private final RecordingSettings recording;
    private final SpeechWarnings warnings;
    private final SpeechSettings speechSettings;
    private final AiBroadcastStore aiBroadcasts;
    private final AiHostStage stage;

    BroadcastService(
            BroadcastRepository broadcasts,
            LiveBroadcastQuery liveBroadcasts,
            BroadcastVideoStore videos,
            BroadcastTimeLimit timeLimit,
            BroadcastProductStore products,
            RecordingSettings recording,
            SpeechWarnings warnings,
            SpeechSettings speechSettings,
            AiBroadcastStore aiBroadcasts,
            AiHostStage stage) {
        this.broadcasts = broadcasts;
        this.liveBroadcasts = liveBroadcasts;
        this.videos = videos;
        this.timeLimit = timeLimit;
        this.products = products;
        this.recording = recording;
        this.warnings = warnings;
        this.speechSettings = speechSettings;
        this.aiBroadcasts = aiBroadcasts;
        this.stage = stage;
    }

    List<LiveBroadcastResponse> live() {
        return liveBroadcasts.findAll();
    }

    BroadcastResponse get(long id) {
        return broadcasts
                .findById(id)
                .map(broadcast ->
                        BroadcastResponse.from(
                                broadcast,
                                products.findCompanyNickname(id),
                                timeLimit.endsAt(broadcast),
                                playbackUrl(broadcast),
                                recording.enabled() && !broadcast.replayDeleted(),
                                speechSettings.current().active(),
                                warnings.sound(id),
                                products.findCurrent(id).orElse(null),
                                products.findAll(id),
                                aiBroadcasts.isAi(id) ? stage.scene(id, Instant.now()) : null))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }

    private String playbackUrl(Broadcast broadcast) {
        return broadcast.getStatus() == BroadcastStatus.LIVE
                ? videos.findPlaybackUrl(broadcast.getId()).orElse(null)
                : null;
    }
}
