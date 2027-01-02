package com.tcomuse.global.realtime;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;

/**
 * {@code docs/api.md} 6장의 주소만 열고 나머지는 모두 거부한다.
 *
 * <p>내장 브로커는 {@code /sub/**} 같은 와일드카드 구독을 받아들인다. 앞부분만 비교하면 모든 방송을 한 번에 엿들을 수 있으므로 주소 전체를 비교한다.
 */
class StompAccessInterceptor implements ChannelInterceptor {

    private static final Pattern PUBLIC_TOPIC = Pattern.compile("/sub/broadcasts/(\\d{1,18})");
    private static final Pattern CHAT = Pattern.compile("/pub/broadcasts/\\d{1,18}/chat");
    private static final String MY_NOTICES = "/user/queue/notices";

    private final TopicGuard guard;

    StompAccessInterceptor(TopicGuard guard) {
        this.guard = guard;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message; // 연결이 살아 있는지 확인하는 신호(heartbeat)
        }
        switch (command) {
            // 로그인하지 않은 시청자도 연결할 수 있다. 로그인 확인은 주소별로 한다.
            case CONNECT, STOMP, UNSUBSCRIBE, DISCONNECT -> {}
            case SUBSCRIBE -> checkSubscribe(accessor);
            case SEND -> checkSend(accessor);
            default -> throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return message;
    }

    private void checkSubscribe(StompHeaderAccessor accessor) {
        String destination = String.valueOf(accessor.getDestination());
        if (destination.equals(MY_NOTICES)) {
            requireLogin(accessor);
            return;
        }
        Matcher topic = PUBLIC_TOPIC.matcher(destination);
        if (!topic.matches() || guard.hides(Long.parseLong(topic.group(1)), memberId(accessor))) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /** {@code Principal}의 이름은 회원 번호다. */
    private static Long memberId(StompHeaderAccessor accessor) {
        return accessor.getUser() == null ? null : Long.valueOf(accessor.getUser().getName());
    }

    private static void checkSend(StompHeaderAccessor accessor) {
        if (!CHAT.matcher(String.valueOf(accessor.getDestination())).matches()) {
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
