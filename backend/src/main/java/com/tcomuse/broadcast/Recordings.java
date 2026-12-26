package com.tcomuse.broadcast;

import java.net.URI;
import java.time.Instant;
import java.util.List;

/** 방송 중에도 계속 쌓이는 녹화를 읽는다. 읽지 못하면 {@link RuntimeException}을 던진다. */
interface Recordings {

    /**
     * 녹화 하나. 쇼호스트의 영상이 끊겼다 이어지면 방송 하나에 여러 개가 생긴다.
     *
     * @param startedAt 녹화를 시작한 때
     * @param playlistUrl 시청자가 볼 수 있는 재생 목록의 주소. 영상 조각의 주소는 여기서부터 센다
     * @param playlist 지금까지 녹화한 HLS 재생 목록
     */
    record Recording(Instant startedAt, URI playlistUrl, String playlist) {}

    /** 이 채널의 녹화를 시작한 순서대로. 아직 쌓이지 않았으면 비어 있다. */
    List<Recording> findAll(String channelArn);
}
