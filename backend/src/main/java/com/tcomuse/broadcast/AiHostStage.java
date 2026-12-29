package com.tcomuse.broadcast;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** 방송마다 AI 진행자가 지금 하는 말. 중간에 들어온 손님이 읽는다. 임시(#315): 서버 한 대의 메모리에 있다. */
@Component
class AiHostStage {

    private final Map<Long, HostLine> lines = new ConcurrentHashMap<>();

    Optional<HostLine> find(long broadcastId) {
        return Optional.ofNullable(lines.get(broadcastId));
    }

    void put(long broadcastId, HostLine line) {
        lines.put(broadcastId, line);
    }

    void clear(long broadcastId) {
        lines.remove(broadcastId);
    }
}
