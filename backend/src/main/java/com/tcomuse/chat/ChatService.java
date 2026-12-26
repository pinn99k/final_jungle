package com.tcomuse.chat;

import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.chat.ChatStore.Chat;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class ChatService {

    private static final int MAX_LENGTH = 200;
    private static final int PAGE_SIZE = 50;

    private final BroadcastRepository broadcasts;
    private final ChatStore chats;
    private final RealtimePublisher publisher;

    ChatService(BroadcastRepository broadcasts, ChatStore chats, RealtimePublisher publisher) {
        this.broadcasts = broadcasts;
        this.chats = chats;
        this.publisher = publisher;
    }

    List<Chat> recent(long broadcastId, long afterId) {
        find(broadcastId);
        return chats.recent(broadcastId, afterId, PAGE_SIZE);
    }

    /** 다시 보낸 글도 모두에게 한 번 더 간다. 화면이 같은 번호의 글을 하나만 보이므로 두 번 보이지 않는다. */
    @Transactional
    void write(long broadcastId, long memberId, UUID clientId, String body) {
        String text = body == null ? "" : body.strip();
        if (clientId == null || text.isEmpty() || text.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "채팅은 1자부터 200자까지 쓸 수 있습니다.");
        }
        Broadcast broadcast = find(broadcastId);
        broadcast.requireLive();
        Instant now = Instant.now();
        chats.add(broadcastId, memberId, clientId, text, now, broadcast.offsetMsAt(now));
        // 다른 방송에 쓴 글의 번호로 오면, 그 글이 이 방송에 뜨지 않게 거절한다.
        Chat chat =
                chats.find(broadcastId, memberId, clientId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED));
        publisher.toBroadcast(new RealtimeMessage("CHAT_MESSAGE", broadcastId, chat));
    }

    private Broadcast find(long broadcastId) {
        return broadcasts
                .findById(broadcastId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
