package com.tcomuse.global.realtime;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;

/**
 * 연동 계약 v0 4.1의 접근 규칙. 여기 적힌 주소만 열고 나머지는 모두 거부한다.
 *
 * <p>내장 브로커는 {@code /sub/broadcast/*}{@code /alerts} 같은 와일드카드 구독을 받아들인다. 앞부분만 비교하면 모든 방송을 한 번에 엿들을
 * 수 있으므로 주소 전체를 비교한다.
 */
class StompAccessInterceptor implements ChannelInterceptor {

    private static final Pattern PUBLIC_TOPIC =
            Pattern.compile("/sub/broadcast/\\d{1,18}/(chat|deal|alerts)");
    private static final Pattern CHAT_SEND = Pattern.compile("/pub/broadcast/\\d{1,18}/chat");
    private static final String MY_ALERTS = "/user/queue/alerts";

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message; // 연결이 살아 있는지 확인하는 신호(heartbeat)
        }
        switch (command) {
            // 비로그인 시청자도 연결할 수 있다. 로그인 확인은 주소별로 한다.
            case CONNECT, STOMP, UNSUBSCRIBE, DISCONNECT -> {}
            case SUBSCRIBE -> checkSubscribe(accessor);
            case SEND -> checkSend(accessor);
            default -> throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return message;
    }

    // 운영자 주소(/sub/admin/alerts)는 역할(#95)이 생기면 ADMIN에게만 연다. 그전까지는 모두 거부한다.
    private static void checkSubscribe(StompHeaderAccessor accessor) {
        String destination = String.valueOf(accessor.getDestination());
        if (destination.equals(MY_ALERTS)) {
            requireLogin(accessor);
        } else if (!PUBLIC_TOPIC.matcher(destination).matches()) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private static void checkSend(StompHeaderAccessor accessor) {
        if (!CHAT_SEND.matcher(String.valueOf(accessor.getDestination())).matches()) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        requireLogin(accessor);
    }

    private static void requireLogin(StompHeaderAccessor accessor) {
        if (accessor.getUser() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }
}
