package com.tcomuse.chat;

import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastEventStore;
import com.tcomuse.broadcast.BroadcastRepository;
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
    private static final int RECENT = 50;

    private final BroadcastRepository broadcasts;
    private final BroadcastEventStore events;
    private final ProfanityFilter profanity;
    private final ChatStore chats;
    private final RealtimePublisher publisher;

    ChatService(
            BroadcastRepository broadcasts,
            BroadcastEventStore events,
            ProfanityFilter profanity,
            ChatStore chats,
            RealtimePublisher publisher) {
        this.broadcasts = broadcasts;
        this.events = events;
        this.profanity = profanity;
        this.chats = chats;
        this.publisher = publisher;
    }

    List<ChatResponse> recent(long broadcastId) {
        find(broadcastId);
        return chats.recent(broadcastId, RECENT);
    }

    /**
     * 다시 보낸 글도 모두에게 한 번 더 간다. 쓴 사람이 처음의 소식을 놓쳤을 수 있어서다. 화면은 이미 있는 글을 버린다.
     *
     * <p>욕설이라 거절할 때도 막은 사실은 남아야 해서, 예외를 던져도 저장한 것을 되돌리지 않는다. 다른 거절은 적은 것이 없다.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    void write(long broadcastId, long memberId, UUID clientId, String body) {
        String text = body == null ? "" : body.strip();
        if (clientId == null || text.isEmpty() || text.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "채팅은 1자부터 200자까지 쓸 수 있습니다.");
        }
        Broadcast broadcast = find(broadcastId);
        broadcast.requireLive();
        Instant now = Instant.now();
        if (profanity.matches(text)) {
            events.chatBlocked(broadcast, memberId, now);
            throw new BusinessException(ErrorCode.PROFANITY);
        }
        // 가린 글만 저장한다. 원래 글은 DB에도 남지 않아 어느 길로 읽어도 새지 않는다.
        String masked = PersonalInfo.mask(text);
        chats.add(broadcastId, memberId, clientId, masked, now, broadcast.offsetMsAt(now));
        // 다른 방송에 쓴 글의 번호로 오면 저장되지 않고, 이 방송에서도 찾지 못한다.
        ChatResponse chat =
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
