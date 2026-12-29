package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 위험한 말이 나온 방송의 소리를 끄고, 바로잡으면 켠다 (R-501, R-502).
 *
 * <p>소리는 진행 화면이 끈다. 여기서는 꺼져 있어야 하는지를 정하고 알린다. 걸린 말과 까닭은 쇼호스트에게만 간다.
 *
 * <p>방송을 읽은 트랜잭션 안에서 부르지 않는다. 먼저 읽어 둔 것이 있으면 잠근 뒤에도 옛 상태가 보인다.
 */
@Service
@Transactional
public class SpeechWarnings {

    /** 아직 풀리지 않은 말 하나. */
    record Open(
            long id,
            WarningKind kind,
            String word,
            String reason,
            String advice,
            Instant spokenAt) {}

    /**
     * 쇼호스트에게만 가는 것. 소식 {@code SPEECH_WARNINGS_CHANGED}에도 담는다.
     *
     * @param version 클수록 새것이다
     * @param released 이번에 모두 풀려 소리가 켜졌으면 푼 까닭. 아니면 {@code null}이다
     */
    record ForHost(long version, List<Open> open, ReleasedBy released) {}

    /**
     * 시청자에게 가는 것. 소식 {@code SOUND_CHANGED}에도 담는다.
     *
     * @param version 클수록 새것이다
     * @param note 바로잡은 내용 한 줄. 바로잡아 켜진 소식에만 있다
     */
    record Sound(boolean off, long version, String note) {}

    private final BroadcastRepository broadcasts;
    private final SpeechWarningStore store;
    private final RealtimePublisher publisher;

    SpeechWarnings(
            BroadcastRepository broadcasts, SpeechWarningStore store, RealtimePublisher publisher) {
        this.broadcasts = broadcasts;
        this.store = store;
        this.publisher = publisher;
    }

    /** 위험한 말을 했다. 끝난 방송이면 아무것도 하지 않는다. */
    public void caught(long broadcastId, WarningKind kind, List<String> words, Instant spokenAt) {
        Broadcast broadcast = broadcasts.findWithLockById(broadcastId).orElseThrow();
        if (broadcast.getStatus() != BroadcastStatus.LIVE) {
            return;
        }
        boolean wasOff = !store.findOpen(broadcastId).isEmpty();
        boolean added = false;
        for (String word : words) {
            added |= store.add(broadcastId, kind, word, spokenAt);
        }
        if (!added) {
            return;
        }
        ForHost now = tellHost(broadcast, null);
        if (!wasOff) {
            tellViewers(broadcastId, new Sound(true, now.version(), null));
        }
    }

    /** 이 종류의 말을 바로잡았다. */
    public void corrected(long broadcastId, WarningKind kind) {
        Broadcast broadcast = broadcasts.findWithLockById(broadcastId).orElseThrow();
        List<Long> ids =
                store.findOpen(broadcastId).stream()
                        .filter(each -> each.kind() == kind)
                        .map(Open::id)
                        .toList();
        release(broadcast, ids, ReleasedBy.CORRECTED, kind.corrected);
    }

    @Transactional(readOnly = true)
    ForHost forHost(long broadcastId, long hostId) {
        broadcasts.findByIdAndHostId(broadcastId, hostId).orElseThrow(SpeechWarnings::notFound);
        return new ForHost(store.version(broadcastId), store.findOpen(broadcastId), null);
    }

    /** 쇼호스트가 직접 풀거나, 바로잡는 말을 들을 수 없어 진행 화면이 푼다. 화면에 보이던 것만 푼다. */
    ForHost release(long broadcastId, long hostId, List<Long> ids, boolean lost) {
        Broadcast broadcast =
                broadcasts
                        .findWithLockByIdAndHostId(broadcastId, hostId)
                        .orElseThrow(SpeechWarnings::notFound);
        broadcast.requireLive();
        release(broadcast, ids, lost ? ReleasedBy.LOST : ReleasedBy.HOST, null);
        return new ForHost(store.version(broadcastId), store.findOpen(broadcastId), null);
    }

    @Transactional(readOnly = true)
    Sound sound(long broadcastId) {
        // 번호를 먼저 읽는다. 사이에 바뀌면 옛 상태에 새 번호가 붙어 뒤에 온 소식을 버리게 된다.
        long version = store.version(broadcastId);
        return new Sound(!store.findOpen(broadcastId).isEmpty(), version, null);
    }

    private void release(Broadcast broadcast, List<Long> ids, ReleasedBy by, String note) {
        if (store.release(broadcast.getId(), ids, by, Instant.now()) == 0) {
            return;
        }
        boolean on = store.findOpen(broadcast.getId()).isEmpty();
        ForHost now = tellHost(broadcast, on ? by : null);
        if (on) {
            tellViewers(broadcast.getId(), new Sound(false, now.version(), note));
        }
    }

    private ForHost tellHost(Broadcast broadcast, ReleasedBy released) {
        long id = broadcast.getId();
        ForHost now = new ForHost(store.version(id), store.findOpen(id), released);
        publisher.toMember(
                broadcast.getHostId(), new RealtimeMessage("SPEECH_WARNINGS_CHANGED", id, now));
        return now;
    }

    private void tellViewers(long broadcastId, Sound sound) {
        publisher.toBroadcast(new RealtimeMessage("SOUND_CHANGED", broadcastId, sound));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다.");
    }
}
