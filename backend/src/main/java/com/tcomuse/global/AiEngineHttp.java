package com.tcomuse.global;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** ai-engine을 부르는 HTTP 클라이언트. 기다릴 수 있는 시간은 기능마다 달라 부르는 쪽이 정한다. */
public final class AiEngineHttp {

    private AiEngineHttp() {}

    public static RestClient client(Duration timeout) {
        // uvicorn은 HTTP/2로 바꾸자는 요청을 알아듣지 못하고 경고를 남긴다.
        HttpClient http =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(timeout)
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().requestFactory(factory).build();
    }
}
