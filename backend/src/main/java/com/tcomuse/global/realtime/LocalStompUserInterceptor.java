package com.tcomuse.global.realtime;

import org.springframework.context.annotation.Profile;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * 로그인(#95) 전까지 쓰는 로컬 전용 임시 사용자. CONNECT의 {@code X-Dev-Member-Id} 숫자를 회원 ID로 믿는다.
 *
 * <p>누구나 꾸밀 수 있으므로 운영에서는 쓰지 않는다. 로그인이 붙으면 세션의 사용자가 연결에 자동으로 붙으므로 이 파일을 지운다.
 */
@Component
@Profile("local")
class LocalStompUserInterceptor implements ChannelInterceptor {

    static final String HEADER = "X-Dev-Member-Id";

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor != null
                && accessor.getUser() == null
                && StompCommand.CONNECT.equals(accessor.getCommand())) {
            String memberId = accessor.getFirstNativeHeader(HEADER);
            if (memberId != null && memberId.matches("\\d{1,18}")) {
                accessor.setUser(() -> memberId);
            }
        }
        return message;
    }
}
