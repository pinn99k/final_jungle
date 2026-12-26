package com.tcomuse.global.realtime;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

/** 거부 이유를 REST와 같은 에러 코드로 알린다. 서버 안쪽 오류 문구는 내보내지 않는다. ERROR를 보내면 연결도 닫힌다. */
class StompErrorHandler extends StompSubProtocolErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(StompErrorHandler.class);

    @Override
    public Message<byte[]> handleClientMessageProcessingError(
            Message<byte[]> clientMessage, Throwable ex) {
        ErrorCode code =
                switch (NestedExceptionUtils.getMostSpecificCause(ex)) {
                    case BusinessException business -> business.errorCode();
                    case CsrfException csrf -> ErrorCode.FORBIDDEN;
                    default -> ErrorCode.INTERNAL_ERROR;
                };
        if (code == ErrorCode.INTERNAL_ERROR) {
            log.error("STOMP message failed", ex);
        } else {
            log.warn("STOMP rejected: code={}", code.name());
        }
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.ERROR);
        accessor.setMessage(code.name());
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
