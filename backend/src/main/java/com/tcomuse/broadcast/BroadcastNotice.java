package com.tcomuse.broadcast;

import java.time.Instant;

/**
 * 채팅 맨 위에 붙는 공지.
 *
 * @param postedAt 한 방송 안에서는 나중에 올린 공지일수록 늘 늦어, 화면이 늦게 온 소식을 가려낸다
 */
record BroadcastNotice(String body, Instant postedAt) {}
