package com.tcomuse.chat;

import java.util.UUID;

/** 공개 채팅이 저장된 트랜잭션 안에서만 질문을 접수한다. */
public interface ChatQuestionSink {
    void accept(long broadcast, long member, long product, long chat, UUID clientId, String masked);
}
