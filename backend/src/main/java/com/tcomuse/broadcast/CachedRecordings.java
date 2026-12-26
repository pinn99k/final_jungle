package com.tcomuse.broadcast;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** 여러 명이 한꺼번에 장면을 열어도 S3에는 채널마다 한 번만 묻는다. */
class CachedRecordings implements Recordings, AutoCloseable {

    private static final Duration KEEP = Duration.ofSeconds(3);

    private record Kept(List<Recording> recordings, Instant until) {}

    private final S3Recordings source;
    private final ConcurrentHashMap<String, Kept> kept = new ConcurrentHashMap<>();

    CachedRecordings(S3Recordings source) {
        this.source = source;
    }

    @Override
    public List<Recording> findAll(String channelArn) {
        Instant now = Instant.now();
        kept.entrySet()
                .removeIf(each ->
                        !each.getKey().equals(channelArn) && each.getValue().until().isBefore(now));
        return kept.compute(
                        channelArn,
                        (arn, before) ->
                                before != null && now.isBefore(before.until())
                                        ? before
                                        : new Kept(source.findAll(arn), Instant.now().plus(KEEP)))
                .recordings();
    }

    @Override
    public void close() {
        source.close();
    }
}
