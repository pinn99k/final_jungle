package com.tcomuse.chat;

import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.broadcast.AiTrialGate;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.broadcast.BroadcastEventStore;
import com.tcomuse.broadcast.BroadcastRepository;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class ChatService {

    private static final int MAX_LENGTH = 200;
    private static final int RECENT = 50;
    // 여러 줄로 나눠 쓴 욕을 찾으려고 이어 보는 시간
    private static final Duration JOINED = Duration.ofSeconds(10);

    private final BroadcastRepository broadcasts;
    private final BroadcastEventStore events;
    private final ProfanityFilter profanity;
    private final ChatStore chats;
    private final ActiveMembers activeMembers;
    private final AiTrialGate gate;

    ChatService(
            BroadcastRepository broadcasts,
            BroadcastEventStore events,
            ProfanityFilter profanity,
            ChatStore chats,
            ActiveMembers activeMembers,
            AiTrialGate gate) {
        this.broadcasts = broadcasts;
        this.events = events;
        this.profanity = profanity;
        this.chats = chats;
        this.activeMembers = activeMembers;
        this.gate = gate;
    }

    List<RecentChatResponse> recent(long broadcastId, Optional<Long> readerId) {
        find(broadcastId, readerId);
        return chats.recent(broadcastId, readerId, RECENT);
    }

    /** 다시 보낸 글이면 {@code isNew}가 false이고 {@code chat}은 처음에 저장한 글이다. */
    record Written(ChatResponse chat, boolean isNew) {}

    /**
     * 글을 저장하고 모두에게 보낼 모양으로 돌려준다.
     *
     * <p>욕설이라 거절할 때도 막은 사실은 남아야 해서, 예외를 던져도 저장한 것을 되돌리지 않는다. 다른 거절은 적은 것이 없다.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    Written write(long broadcastId, long memberId, UUID clientId, String body) {
        String text = body == null ? "" : body.strip();
        if (clientId == null || text.isEmpty() || text.length() > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "채팅은 1자부터 200자까지 쓸 수 있습니다.");
        }
        Broadcast broadcast = find(broadcastId, Optional.of(memberId));
        broadcast.requireLive();
        activeMembers.requireActive(memberId);
        Instant now = Instant.now();
        if (profanity.matches(text)
                || profanity.matches(
                        chats.writtenSince(broadcastId, memberId, clientId, now.minus(JOINED)),
                        text)) {
            events.chatBlocked(broadcast, memberId, now);
            throw new BusinessException(ErrorCode.PROFANITY);
        }
        // 가린 글만 저장한다. 원래 글은 DB에도 남지 않아 어느 길로 읽어도 새지 않는다.
        String masked = PersonalInfo.mask(text);
        boolean isNew =
                chats.add(broadcastId, memberId, clientId, masked, now, broadcast.offsetMsAt(now));
        // 다른 방송에 쓴 글의 번호로 오면 저장되지 않고, 이 방송에서도 찾지 못한다.
        return chats.find(broadcastId, memberId, clientId)
                .map(chat -> new Written(chat, isNew))
                .orElseThrow(() -> new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED));
    }

    private Broadcast find(long broadcastId, Optional<Long> memberId) {
        return broadcasts
                .findById(broadcastId)
                .filter(broadcast -> !gate.hides(broadcast, memberId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
