package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.springframework.stereotype.Component;

/** 방금 튼 소리를 잠시 기억한다. 손님 수백 명이 한꺼번에 받아도 ai-engine에는 한 번만 묻는다. */
@Component
class AiHostSounds {

    /** 임시. 소리 하나가 50KB쯤이라 모두 합쳐 15MB쯤이다. */
    private static final int KEEP = 300;

    private final AiHostEngine engine;
    private final AiHostStage stage;

    private final Map<String, CompletableFuture<byte[]>> recent =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<String, CompletableFuture<byte[]>> eldest) {
                    return size() > KEEP;
                }
            };

    AiHostSounds(AiHostEngine engine, AiHostStage stage) {
        this.engine = engine;
        this.stage = stage;
    }

    byte[] get(long broadcastId, String key) {
        if (!stage.isOn(broadcastId)) {
            throw missing();
        }
        CompletableFuture<byte[]> mine = new CompletableFuture<>();
        CompletableFuture<byte[]> found;
        synchronized (recent) {
            found = recent.putIfAbsent(key, mine);
        }
        if (found == null) {
            found = mine;
            try {
                mine.complete(engine.sound(key).orElseThrow(AiHostSounds::missing));
            } catch (RuntimeException e) {
                // 못 받은 것은 기억하지 않는다. 다음 사람이 다시 묻는다.
                synchronized (recent) {
                    recent.remove(key, mine);
                }
                mine.completeExceptionally(e);
            }
        }
        try {
            return found.join();
        } catch (CompletionException e) {
            throw missing();
        }
    }

    private static BusinessException missing() {
        return new BusinessException(ErrorCode.NOT_FOUND, "없는 소리입니다.");
    }
}
