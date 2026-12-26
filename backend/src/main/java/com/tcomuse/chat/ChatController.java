package com.tcomuse.chat;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.global.response.ApiResponse;
import java.security.Principal;
import java.util.List;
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

    private final ChatService service;
    private final RealtimePublisher publisher;

    ChatController(ChatService service, RealtimePublisher publisher) {
        this.service = service;
        this.publisher = publisher;
    }

    record ChatRequest(UUID clientId, String body) {}

    record Rejection(UUID clientId, String code) {}

    @GetMapping("/api/broadcasts/{id}/chats")
    ApiResponse<List<ChatResponse>> recent(@PathVariable long id) {
        return ApiResponse.ok(service.recent(id));
    }

    /** 웹소켓에는 답이 없다. 올라가지 않은 까닭은 쓴 사람에게 따로 보낸다. */
    @MessageMapping("/broadcasts/{id}/chat")
    void write(@DestinationVariable long id, @Payload ChatRequest request, Principal sender) {
        // 이름표의 이름은 서버가 붙인 회원 번호다. 로그인했는지는 StompAccessInterceptor가 먼저 확인했다.
        long memberId = Long.parseLong(sender.getName());
        ErrorCode failure;
        try {
            service.write(id, memberId, request.clientId(), request.body());
            return;
        } catch (BusinessException e) {
            failure = e.errorCode();
        } catch (RuntimeException e) {
            log.error("Chat failed: broadcastId={}", id, e);
            failure = ErrorCode.INTERNAL_ERROR;
        }
        publisher.toMember(
                memberId,
                new RealtimeMessage(
                        "CHAT_REJECTED", id, new Rejection(request.clientId(), failure.name())));
    }
}
