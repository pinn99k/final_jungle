package com.tcomuse.chat;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 모두가 보는 글 하나. */
record ChatResponse(
        long id,
        String nickname,
        String body,
        long offsetMs,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long questionProductId) {
    ChatResponse(long id, String nickname, String body, long offsetMs) {
        this(id, nickname, body, offsetMs, null);
    }
}
