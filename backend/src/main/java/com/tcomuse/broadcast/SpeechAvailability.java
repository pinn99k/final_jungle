package com.tcomuse.broadcast;

/** 방송 중 음성 받아쓰기가 지금 켜져 있는지 알려 준다. */
public interface SpeechAvailability {

    boolean active();
}
