package com.tcomuse.global.realtime;

/** 서버가 화면으로 보내는 모든 소식의 겉모양. {@code docs/api.md} 6장. */
public record RealtimeMessage(String type, long broadcastId, Object data) {}
