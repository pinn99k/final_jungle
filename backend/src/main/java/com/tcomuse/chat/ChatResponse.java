package com.tcomuse.chat;

/** 모두가 보는 글 하나. */
record ChatResponse(long id, String nickname, String body, long offsetMs) {}
