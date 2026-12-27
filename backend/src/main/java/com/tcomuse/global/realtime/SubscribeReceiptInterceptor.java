package com.tcomuse.global.realtime;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.user.UserDestinationMessageHandler;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;

/**
 * 듣기가 시작됐다고 화면에 알린다. 내장 브로커는 듣기를 받아 주기만 하고 대답하지 않는다.
 *
 * <p>화면은 이 대답을 받은 뒤에 방송과 채팅을 읽는다. 대답이 없으면 읽은 뒤 듣기 전에 온 소식을 영영 놓친다.
 */
class SubscribeReceiptInterceptor implements ExecutorChannelInterceptor {

    private static final String USER_PREFIX = "/user/";

    private final MessageChannel outbound;

    SubscribeReceiptInterceptor(MessageChannel outbound) {
        this.outbound = outbound;
    }

    @Override
    public void afterMessageHandled(
            Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
        if (ex != null) {
            return;
        }
        StompHeaderAccessor request =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (request == null
                || request.getCommand() != StompCommand.SUBSCRIBE
                || request.getReceipt() == null
                || !startsListening(handler, request.getDestination())) {
            return;
        }
        StompHeaderAccessor receipt = StompHeaderAccessor.create(StompCommand.RECEIPT);
        receipt.setReceiptId(request.getReceipt());
        receipt.setSessionId(request.getSessionId());
        outbound.send(MessageBuilder.createMessage(new byte[0], receipt.getMessageHeaders()));
    }

    /**
     * 처리기마다 따로 불린다. 개인 주소는 브로커가 그냥 지나치고, {@link UserDestinationMessageHandler}가 그 연결만의 주소로 바꿔 브로커에
     * 넣는다. 브로커가 지나친 때에 대답하면 듣기 전에 온 소식을 놓친다.
     */
    private static boolean startsListening(MessageHandler handler, String destination) {
        return destination != null && destination.startsWith(USER_PREFIX)
                ? handler instanceof UserDestinationMessageHandler
                : handler instanceof SimpleBrokerMessageHandler;
    }
}
