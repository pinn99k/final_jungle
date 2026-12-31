package com.tcomuse.broadcast;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** 방송마다 AI 진행자가 지금 하는 말과 채팅에 한 답. 중간에 들어온 손님이 읽는다. 임시(#315): 서버 한 대의 메모리에 있다. */
@Component
class AiHostStage {

    /** 임시. 채팅을 처음 열 때 주는 글의 수와 비슷하게, 답도 이만큼만 기억한다. */
    private static final int KEEP = 50;

    /**
     * 방송에 막 들어온 화면이 읽는 것.
     *
     * @param line 지금 하는 말. 말하지 않는 동안은 {@code null}이다
     * @param sounds 미리 받아 둘 소리의 주소. 곧 할 말과, 다 팔렸을 때처럼 갑자기 할 말이다
     */
    record Scene(HostLine line, List<String> sounds, List<HostReply> replies) {

        static final Scene EMPTY = new Scene(null, List.of(), List.of());
    }

    private record Said(HostLine line, Instant startsAt, Instant endsAt) {}

    private final Set<Long> ready = ConcurrentHashMap.newKeySet();
    private final Map<Long, Said> lines = new ConcurrentHashMap<>();
    private final Map<Long, List<String>> sounds = new ConcurrentHashMap<>();
    private final Map<Long, List<HostReply>> replies = new ConcurrentHashMap<>();

    /** 첫 이야기의 소리까지 만들어 두어 켜도 되는 방송인지. */
    boolean isReady(long broadcastId) {
        return ready.contains(broadcastId);
    }

    void setReady(long broadcastId, boolean now) {
        if (now) {
            ready.add(broadcastId);
        } else {
            ready.remove(broadcastId);
        }
    }

    /** AI가 진행하고 있는 방송인지. */
    boolean isOn(long broadcastId) {
        return sounds.containsKey(broadcastId);
    }

    Scene scene(long broadcastId, Instant now) {
        Said said = lines.get(broadcastId);
        HostLine line =
                said == null || said.endsAt().isBefore(now)
                        ? null
                        : said.line().startingIn(Duration.between(now, said.startsAt()).toMillis());
        return new Scene(
                line,
                sounds.getOrDefault(broadcastId, List.of()),
                replies.getOrDefault(broadcastId, List.of()));
    }

    void say(long broadcastId, HostLine line, Instant now) {
        Instant startsAt = now.plusMillis(line.startsInMs());
        lines.put(broadcastId, new Said(line, startsAt, startsAt.plusMillis(line.durationMs())));
    }

    /** 끊긴 말은 그 뒤에 들어온 손님에게 주지 않는다. */
    void cut(long broadcastId, HostCut cut) {
        lines.computeIfPresent(
                broadcastId,
                (id, said) ->
                        said.line().id().equals(cut.lineId())
                                ? new Said(
                                        said.line(),
                                        said.startsAt(),
                                        said.startsAt().plusMillis(cut.stopAfterMs()))
                                : said);
    }

    /** 하던 말이 손님의 화면에서 끝나는 때. */
    Instant silentFrom(long broadcastId) {
        Said said = lines.get(broadcastId);
        return said == null ? Instant.EPOCH : said.endsAt();
    }

    /** 새로 받아 둘 것만 돌려준다. */
    List<String> prepare(long broadcastId, List<String> urls) {
        List<String> before = sounds.getOrDefault(broadcastId, List.of());
        sounds.put(broadcastId, List.copyOf(urls));
        return urls.stream().filter(url -> !before.contains(url)).toList();
    }

    /** 같은 답이 길어진 것이면 바꾼다. */
    void reply(long broadcastId, HostReply reply) {
        replies.merge(
                broadcastId,
                List.of(reply),
                (before, added) -> {
                    List<HostReply> all =
                            Stream.concat(
                                            before.stream()
                                                    .filter(each -> !each.id().equals(reply.id())),
                                            added.stream())
                                    .toList();
                    return all.subList(Math.max(0, all.size() - KEEP), all.size());
                });
    }

    void clear(long broadcastId) {
        ready.remove(broadcastId);
        lines.remove(broadcastId);
        sounds.remove(broadcastId);
        replies.remove(broadcastId);
    }
}
