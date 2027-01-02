package com.tcomuse.global.realtime;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.messaging.web.csrf.CsrfChannelInterceptor;
import org.springframework.security.messaging.web.socket.server.CsrfTokenHandshakeInterceptor;
import org.springframework.session.Session;
import org.springframework.session.web.socket.config.annotation.AbstractSessionWebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * 웹소켓 연결 설정. 서버 한 대의 내장 브로커를 쓴다. 서버를 늘리면 서버끼리 소식을 나누는 길이 더 필요하다(결정 #145).
 *
 * <p>Spring Session의 부모 클래스가 로그인 세션과 연결을 묶는다. 세션이 끝나면(로그아웃, 만료, 계정 정지) 그 세션의 연결도 닫는다.
 */
@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig extends AbstractSessionWebSocketMessageBrokerConfigurer<Session> {

    private static final long HEARTBEAT_MILLIS = 10_000;
    private static final int MAX_FRAME_BYTES = 16 * 1024;

    private final MessageChannel outbound;
    private final TopicGuard guard;

    WebSocketConfig(
            @Lazy @Qualifier("clientOutboundChannel") MessageChannel outbound,
            @Lazy TopicGuard guard) {
        this.outbound = outbound;
        this.guard = guard;
    }

    /** 허용 출처를 넓히지 않는다. 기본값이 같은 도메인만 받는 것이다. */
    @Override
    protected void configureStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").addInterceptors(new CsrfTokenHandshakeInterceptor());
        registry.setErrorHandler(new StompErrorHandler());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setApplicationDestinationPrefixes("/pub");
        registry.setUserDestinationPrefix("/user");
        registry.enableSimpleBroker("/sub", "/queue")
                .setHeartbeatValue(new long[] {HEARTBEAT_MILLIS, HEARTBEAT_MILLIS})
                .setTaskScheduler(stompHeartbeatScheduler());
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // @EnableWebSocketSecurity의 기본 CSRF 확인은 토큰을 섞어 비교해서, 쿠키 값을 그대로 보내는 우리 화면을 모두 거부한다.
        registration.interceptors(
                new CsrfChannelInterceptor(),
                new StompAccessInterceptor(guard),
                new SubscribeReceiptInterceptor(outbound));
        super.configureClientInboundChannel(registration);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        super.configureWebSocketTransport(registration);
        registration.setMessageSizeLimit(MAX_FRAME_BYTES);
    }

    @Bean
    TaskScheduler stompHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("stomp-heartbeat-");
        return scheduler;
    }
}
