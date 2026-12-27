package com.tcomuse.search;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** ai-engine에 말을 보내 뜻을 비교할 숫자(임베딩)를 받는다. 주소를 비워 두면 뜻 비교를 하지 않는다. */
@Component
class AiEngine {

    /** 손님이 기다리는 동안 부르므로 짧게 끊는다. 결과가 1초 안에 나와야 한다. */
    private static final Duration SEARCH_TIMEOUT = Duration.ofMillis(700);

    private static final Duration FILL_TIMEOUT = Duration.ofSeconds(20);

    private final String url;
    private final RestClient search;
    private final RestClient fill;

    AiEngine(@Value("${app.ai-engine.url}") String url) {
        this.url = url;
        this.search = client(SEARCH_TIMEOUT);
        this.fill = client(FILL_TIMEOUT);
    }

    /** 말마다 숫자 묶음 하나. 다른 모델의 숫자와는 비교할 수 없어 모델 이름을 함께 준다. */
    record Embeddings(String model, List<float[]> vectors) {}

    boolean isOn() {
        return !url.isBlank();
    }

    Embeddings embedForSearch(String text) {
        return embed(search, List.of(text));
    }

    Embeddings embedToFill(List<String> texts) {
        return embed(fill, texts);
    }

    private Embeddings embed(RestClient client, List<String> texts) {
        Embeddings answer =
                client.post()
                        .uri(url + "/embeddings")
                        .body(new Request(texts))
                        .retrieve()
                        .body(Embeddings.class);
        if (answer == null
                || answer.model() == null
                || answer.vectors() == null
                || answer.vectors().size() != texts.size()) {
            throw new IllegalStateException("ai-engine의 답이 약속한 모양이 아니다");
        }
        return answer;
    }

    private record Request(List<String> texts) {}

    private static RestClient client(Duration timeout) {
        // uvicorn은 HTTP/2로 바꾸자는 요청을 알아듣지 못하고 경고를 남긴다.
        java.net.http.HttpClient http =
                java.net.http.HttpClient.newBuilder()
                        .version(java.net.http.HttpClient.Version.HTTP_1_1)
                        .connectTimeout(timeout)
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().requestFactory(factory).build();
    }
}
