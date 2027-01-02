package com.tcomuse.broadcast;

/**
 * 진행자가 하던 말을 끊었다. 소식 {@code HOST_CUT}에 담는다.
 *
 * @param stopAfterMs 그 말을 시작한 때부터 이만큼 지난 곳에서 소리, 입, 자막을 함께 멈춘다
 */
record HostCut(String lineId, long stopAfterMs) {}
