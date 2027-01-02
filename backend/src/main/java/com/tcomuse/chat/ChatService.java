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
import java.util.Objects;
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
    private final ChatQuestionSink questions;
    private final ActiveMembers activeMembers;
    private final AiTrialGate gate;

    ChatService(
            BroadcastRepository broadcasts,
            BroadcastEventStore events,
            ProfanityFilter profanity,
            ChatStore chats,
            ChatQuestionSink questions,
            ActiveMembers activeMembers,
            AiTrialGate gate) {
        this.broadcasts = broadcasts;
        this.events = events;
        this.profanity = profanity;
        this.chats = chats;
        this.questions = questions;
        this.activeMembers = activeMembers;
        this.gate = gate;
    }

    List<RecentChatResponse> recent(long broadcastId, Optional<Long> readerId) {
        find(broadcastId, readerId);
        return chats.recent(broadcastId, readerId, RECENT);
    }

    /** 다시 보낸 글이면 {@code isNew}가 false이고 {@code chat}은 처음에 저장한 글이다. */
    record Written(ChatResponse chat, boolean isNew) {}

    /** 욕설 차단 기록만 거절 시에도 남긴다. 질문 접수 실패는 채팅과 함께 되돌린다. */
    private static class Blocked extends BusinessException {
        Blocked() {
            super(ErrorCode.PROFANITY);
        }
    }

    @Transactional(noRollbackFor = Blocked.class)
    Written write(
            long broadcastId,
            long memberId,
            UUID clientId,
            String body,
            boolean question,
            Long questionProductId) {
        if (question != (questionProductId != null) || (question && questionProductId <= 0)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        }
        String text = body == null ? "" : body.strip();
        if (clientId == null
                || text.isEmpty()
                || text.length() > MAX_LENGTH
                || text.indexOf(0) >= 0) {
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
            throw new Blocked();
        }
        // 가린 글만 저장한다. 원래 글은 DB에도 남지 않아 어느 길로 읽어도 새지 않는다.
        String masked = PersonalInfo.mask(text);
        boolean isNew =
                chats.add(broadcastId, memberId, clientId, masked, now, broadcast.offsetMsAt(now));
        // 다른 방송에 쓴 글의 번호로 오면 저장되지 않고, 이 방송에서도 찾지 못한다.
        ChatResponse chat =
                chats.find(broadcastId, memberId, clientId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED));
        if (isNew && question) {
            questions.accept(broadcastId, memberId, questionProductId, chat.id(), clientId, masked);
            chat =
                    new ChatResponse(
                            chat.id(),
                            chat.nickname(),
                            chat.body(),
                            chat.offsetMs(),
                            questionProductId);
        } else if (!Objects.equals(chat.questionProductId(), questionProductId)
                || (question && !masked.equals(chat.body()))) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return new Written(chat, isNew);
    }

    private Broadcast find(long broadcastId, Optional<Long> memberId) {
        return broadcasts
                .findById(broadcastId)
                .filter(broadcast -> !gate.hides(broadcast, memberId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
    }
}
