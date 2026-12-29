package com.tcomuse.broadcast;

/**
 * 진행자가 손님의 글을 알아챘다. 말로 하는 답은 곧 {@link HostLine}으로 온다.
 *
 * @param lineId 알아챌 때 하고 있던 말. 없으면 {@code null}이다
 * @param stopAfterMs 하던 말을 끊을 곳. 그 말을 시작한 때부터 센다. 끝까지 말하면 {@code null}이다
 */
record HostNotice(String nickname, String text, String lineId, Long stopAfterMs) {}
