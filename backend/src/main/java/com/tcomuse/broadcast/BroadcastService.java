package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.speech.SpeechSettings;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
    private final AiTrialGate gate;
    private final AiTrialStock trialStock;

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
            AiHostStage stage,
            AiTrialGate gate,
            AiTrialStock trialStock) {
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
        this.gate = gate;
        this.trialStock = trialStock;
    }

    List<LiveBroadcastResponse> live() {
        return liveBroadcasts.findAll();
    }

    /** 공유하는 사람이 운영자여도 공유 앱과 시청자가 볼 수 있는 자료만 쓴다. */
    Optional<BroadcastShare> share(long id) {
        return broadcasts
                .findById(id)
                .filter(b -> !b.isTrial() && b.publicReplayAt(Instant.now()))
                .filter(b ->
                        b.getStatus() == BroadcastStatus.LIVE
                                || (recording.enabled() && videos.recordingChannel(id).isPresent()))
                .map(b ->
                        new BroadcastShare(id, b.getTitle(), products.shareImage(id).orElse(null)));
    }

    BroadcastResponse get(long id, Optional<CurrentMember> viewer) {
        boolean admin = ReplayManagement.isAdmin(viewer);
        return broadcasts
                .findById(id)
                .filter(broadcast -> !gate.hides(broadcast, viewer.map(CurrentMember::id)))
                .map(broadcast ->
                        BroadcastResponse.from(
                                broadcast,
                                products.participants(id),
                                timeLimit.endsAt(broadcast),
                                playbackUrl(broadcast),
                                recording.enabled()
                                        && !broadcast.replayDeleted()
                                        && (admin || !broadcast.replayHidden()),
                                speechSettings.current().active(),
                                warnings.sound(id),
                                products.findCurrent(id).orElse(null),
                                trialStock.over(id, products.findAll(id)),
                                aiBroadcasts.isAi(id) ? stage.scene(id, Instant.now()) : null))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }

    private String playbackUrl(Broadcast broadcast) {
        return broadcast.getStatus() == BroadcastStatus.LIVE
                ? videos.findPlaybackUrl(broadcast.getId()).orElse(null)
                : null;
    }
}
