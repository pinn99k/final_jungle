package com.tcomuse.broadcast;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** 방송마다 AI 진행자가 지금 하는 말과 채팅에 한 답. 중간에 들어온 손님이 읽는다. 임시(#315): 서버 한 대의 메모리에 있다. */
@Component
class AiHostStage {

    /** 임시. 채팅을 처음 열 때 주는 글의 수와 비슷하게, 답도 이만큼만 기억한다. */
    private static final int KEEP = 50;

    private final Map<Long, HostLine> lines = new ConcurrentHashMap<>();
    private final Map<Long, List<HostReply>> replies = new ConcurrentHashMap<>();

    Optional<HostLine> find(long broadcastId) {
        return Optional.ofNullable(lines.get(broadcastId));
    }

    void put(long broadcastId, HostLine line) {
        lines.put(broadcastId, line);
    }

    /** 오래된 것부터. */
    List<HostReply> findReplies(long broadcastId) {
        return replies.getOrDefault(broadcastId, List.of());
    }

    void addReply(long broadcastId, HostReply reply) {
        replies.merge(
                broadcastId,
                List.of(reply),
                (before, added) ->
                        Stream.concat(before.stream(), added.stream())
                                .skip(Math.max(0, before.size() + 1 - KEEP))
                                .toList());
    }

    void clear(long broadcastId) {
        lines.remove(broadcastId);
        replies.remove(broadcastId);
    }
}
