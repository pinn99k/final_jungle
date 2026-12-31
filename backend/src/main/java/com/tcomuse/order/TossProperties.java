package com.tcomuse.order;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 토스 결제창(구버전)의 'API 개별 연동 키'와 주소. 키가 비어 있으면 주문을 받지 않는다. */
@ConfigurationProperties("app.toss")
record TossProperties(
        @DefaultValue("") String clientKey,
        @DefaultValue("") String secretKey,
        String url,
        Duration readTimeout) {

    boolean isEmpty() {
        return clientKey.isBlank() && secretKey.isBlank();
    }

    /**
     * 실제 돈이 오가는 {@code live_} 키와, 창이 다른 결제위젯 키({@code test_gck_})는 받지 않는다. 앞부분만 있거나, 옮기다 빈칸이나 줄바꿈이
     * 붙은 키도 받지 않는다.
     */
    boolean areTestKeys() {
        return clientKey.matches("test_ck_\\S+") && secretKey.matches("test_sk_\\S+");
    }
}
