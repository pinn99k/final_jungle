package com.tcomuse.chat;

import java.util.UUID;

/** 채팅 하나. {@code clientId}는 쓴 사람의 화면이 자기 글이 올라간 것을 알아보는 번호다. */
record ChatResponse(long id, UUID clientId, String nickname, String body, long offsetMs) {}
