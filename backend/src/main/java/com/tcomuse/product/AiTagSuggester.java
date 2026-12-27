package com.tcomuse.product;

import com.tcomuse.global.AiEngineHttp;
import com.tcomuse.search.ProductTextReader;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** ai-engine의 언어 모델에 묻는다. 느리고 돈이 들고 멈출 수도 있어서, 사전으로 다 채우지 못했을 때만 쓴다. */
@Component
@Order(2)
class AiTagSuggester implements TagSuggester {

    private static final Logger log = LoggerFactory.getLogger(AiTagSuggester.class);

    /** 기업이 단추를 누르고 기다린다. 이보다 늦으면 사전으로 찾은 것만 준다. */
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private static final int MAX_CHOICES = 200;

    private final String url;
    private final RestClient client;
    private final ProductTextReader reader;

    AiTagSuggester(@Value("${app.ai-engine.url}") String url, ProductTextReader reader) {
        this.url = url;
        this.client = AiEngineHttp.client(TIMEOUT);
        this.reader = reader;
    }

    @Override
    public List<TagSuggestion> suggest(ProductText product) {
        if (url.isBlank() || product.written().isEmpty()) {
            return List.of();
        }
        List<String> choices = reader.tagsFor(product.kindId(), MAX_CHOICES);
        Question question =
                new Question(
                        reader.nameOf(product.kindId()).orElse(null),
                        String.join("\n", product.written()),
                        choices,
                        choices.stream().filter(TagEvidence::mayGuess).toList());
        try {
            Reply reply =
                    client.post()
                            .uri(url + "/tag-suggestions")
                            .body(question)
                            .retrieve()
                            .body(Reply.class);
            if (reply == null || reply.tags() == null) {
                throw new IllegalStateException("ai-engine의 답이 약속한 모양이 아니다");
            }
            // 목록에 없는 태그를 지어내면 검색에서 통하지 않는다.
            return reply.tags().stream().filter(tag -> choices.contains(tag.tag())).toList();
        } catch (RuntimeException e) {
            // 상품 글이 로그에 남지 않게 오류의 종류만 적는다.
            log.warn("언어 모델의 태그 추천을 건너뜀: {}", e.getClass().getSimpleName());
            return List.of();
        }
    }

    /**
     * @param kind 기업이 고른 종류. 고르지 않았으면 {@code null}
     * @param guessable {@code tags} 가운데 글에 근거가 없어도 되는 것
     */
    private record Question(String kind, String text, List<String> tags, List<String> guessable) {}

    private record Reply(List<TagSuggestion> tags) {}
}
