package com.tcomuse.chat;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.global.response.ApiResponse;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final FloodGuard floodGuard;
    private final ChatService service;
    private final ChatBroadcaster broadcaster;
    private final RealtimePublisher publisher;

    ChatController(
            FloodGuard floodGuard,
            ChatService service,
            ChatBroadcaster broadcaster,
            RealtimePublisher publisher) {
        this.floodGuard = floodGuard;
        this.service = service;
        this.broadcaster = broadcaster;
        this.publisher = publisher;
    }

    record ChatRequest(UUID clientId, String body, boolean question, Long questionProductId) {}

    /** 글도 함께 돌려준다. 끊긴 사이에 50개 넘게 올라오면, 다시 읽은 최근 글에는 내 글이 없다. */
    record Acceptance(UUID clientId, ChatResponse chat) {}

    /** 도배라서 쉬어야 할 때만 {@code retryAfterSeconds}와 {@code warning}이 있다. */
    record Rejection(
            UUID clientId, String code, Long retryAfterSeconds, FloodGuard.Warning warning) {

        Rejection(UUID clientId, ErrorCode reason) {
            this(clientId, reason.name(), null, null);
        }

        Rejection(UUID clientId, FloodGuard.Rest rest, Instant now) {
            this(
                    clientId,
                    rest.reason().name(),
                    rest.secondsLeft(now).orElse(null),
                    rest.warning().orElse(null));
        }
    }

    @GetMapping("/api/broadcasts/{id}/chats")
    ApiResponse<List<RecentChatResponse>> recent(
            @PathVariable long id, Optional<CurrentMember> me) {
        return ApiResponse.ok(service.recent(id, me.map(CurrentMember::id)));
    }

    /** 웹소켓에는 답이 없다. 올라갔는지, 아니면 왜 올라가지 않았는지는 쓴 사람에게만 따로 보낸다(결정 #212). */
    @MessageMapping("/broadcasts/{id}/chat")
    void write(@DestinationVariable long id, @Payload ChatRequest request, Principal sender) {
        // 이름표의 이름은 서버가 붙인 회원 번호다. 로그인했는지는 StompAccessInterceptor가 먼저 확인했다.
        long memberId = Long.parseLong(sender.getName());
        // 막을 글로 DB를 쓰지 않게 가장 먼저 본다. 욕설이라 올라가지 않은 글도 센다.
        Instant now = Instant.now();
        Optional<FloodGuard.Rest> rest =
                floodGuard.check(id, memberId, request.clientId(), request.body(), now);
        if (rest.isPresent()) {
            reject(id, memberId, new Rejection(request.clientId(), rest.get(), now));
            return;
        }
        ErrorCode failure;
        try {
            // 돌아왔으면 커밋이 끝났다.
            ChatService.Written written =
                    service.write(
                            id,
                            memberId,
                            request.clientId(),
                            request.body(),
                            request.question(),
                            request.questionProductId());
            if (written.isNew()) {
                broadcaster.add(id, written.chat());
            }
            // 다시 보낸 글에도 답한다. 쓴 사람이 첫 답을 놓쳐서 다시 보낸 것이다.
            publisher.toMember(
                    memberId,
                    new RealtimeMessage(
                            "CHAT_ACCEPTED",
                            id,
                            new Acceptance(request.clientId(), written.chat())));
            return;
        } catch (BusinessException e) {
            failure = e.errorCode();
        } catch (RuntimeException e) {
            log.error("Chat failed: broadcastId={}, type={}", id, e.getClass().getSimpleName());
            failure = ErrorCode.INTERNAL_ERROR;
        }
        reject(id, memberId, new Rejection(request.clientId(), failure));
    }

    private void reject(long id, long memberId, Rejection rejection) {
        publisher.toMember(memberId, new RealtimeMessage("CHAT_REJECTED", id, rejection));
    }
}
