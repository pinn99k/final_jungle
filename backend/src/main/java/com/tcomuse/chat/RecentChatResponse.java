package com.tcomuse.chat;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** 최근 글 하나. {@code clientId}는 쓴 사람의 화면이 붙인 번호로, 읽는 사람이 쓴 글에만 있다. 끊긴 사이에 내 글이 올라갔는지 화면이 이것으로 안다. */
record RecentChatResponse(
        long id,
        UUID clientId,
        String nickname,
        String body,
        long offsetMs,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long questionProductId) {}
