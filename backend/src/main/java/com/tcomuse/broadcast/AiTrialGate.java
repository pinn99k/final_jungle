package com.tcomuse.broadcast;

import com.tcomuse.global.realtime.TopicGuard;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** 시험 방송은 켠 사람에게만 보인다. 주소를 아는 손님에게도 없는 방송이다. */
@Component
public class AiTrialGate implements TopicGuard {

    private record Open(long broadcastId, long starterId) {}

    private final AiTrialStore trials;

    /** 끝나지 않은 시험은 많아야 하나다. 끝난 방송에는 더 갈 소식이 없다. */
    private volatile Open open;

    AiTrialGate(AiTrialStore trials) {
        this.trials = trials;
    }

    public boolean hides(Broadcast broadcast, Optional<Long> memberId) {
        return broadcast.isTrial() && !trials.findStarter(broadcast.getId()).equals(memberId);
    }

    @Override
    public boolean hides(long broadcastId, Long memberId) {
        Open now = open;
        return now != null
                && now.broadcastId() == broadcastId
                && !Objects.equals(memberId, now.starterId());
    }

    void remember(Optional<AiTrial> trial) {
        open =
                trial.filter(each -> each.broadcastId() != null)
                        .map(each -> new Open(each.broadcastId(), each.starterId()))
                        .orElse(null);
    }
}
