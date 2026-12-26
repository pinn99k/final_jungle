package com.tcomuse.chat;

import com.tcomuse.chat.ChatStore.Chat;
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
import org.springframework.web.bind.annotation.RequestParam;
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
    ApiResponse<List<Chat>> recent(
            @PathVariable long id, @RequestParam(defaultValue = "0") long afterId) {
        return ApiResponse.ok(service.recent(id, afterId));
    }

    /** 웹소켓에는 답이 없으므로, 올라가지 않은 까닭을 쓴 사람에게 따로 보낸다. */
    @MessageMapping("/broadcasts/{id}/chat")
    void write(@DestinationVariable long id, @Payload ChatRequest request, Principal sender) {
        long memberId = Long.parseLong(sender.getName());
        try {
            service.write(id, memberId, request.clientId(), request.body());
        } catch (BusinessException e) {
            reject(id, memberId, request.clientId(), e.errorCode());
        } catch (RuntimeException e) {
            log.error("Chat failed: broadcastId={}", id, e);
            reject(id, memberId, request.clientId(), ErrorCode.INTERNAL_ERROR);
        }
    }

    private void reject(long broadcastId, long memberId, UUID clientId, ErrorCode code) {
        publisher.toMember(
                memberId,
                new RealtimeMessage(
                        "CHAT_REJECTED", broadcastId, new Rejection(clientId, code.name())));
    }
}
