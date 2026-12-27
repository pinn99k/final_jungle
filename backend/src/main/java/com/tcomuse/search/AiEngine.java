package com.tcomuse.search;

import com.tcomuse.global.AiEngineHttp;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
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
        this.search = AiEngineHttp.client(SEARCH_TIMEOUT);
        this.fill = AiEngineHttp.client(FILL_TIMEOUT);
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
}
