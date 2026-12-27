package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.search.ProductTextReader;
import com.tcomuse.search.SearchVocabulary;
import com.tcomuse.support.IntegrationTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 언어 모델 대신, 정해 둔 답을 돌려주는 가짜 ai-engine으로 본다. */
@IntegrationTest
class AiTagSuggesterTest {

    private static final ProductText TOTE =
            new ProductText("클래식 토트백", "겉감 소가죽", null, null, List.of());

    @Autowired private ProductTextReader reader;
    @Autowired private SearchVocabulary vocabulary;
    @Autowired private DictionaryTagSuggester dictionary;

    private final List<JsonNode> asked = new ArrayList<>();
    private volatile int status = 200;
    private volatile String reply;
    private HttpServer server;
    private TagSuggestionService service;

    @BeforeEach
    void start() throws IOException {
        ObjectMapper json = new ObjectMapper();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext(
                "/tag-suggestions",
                exchange -> {
                    asked.add(json.readTree(exchange.getRequestBody()));
                    byte[] body = reply.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        service = serviceFor("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    @DisplayName("T-123 사전으로 못 찾은 쓰임새를 언어 모델이 짐작하면 근거 없이 권한다")
    void addsGuess() {
        reply = "{\"tags\":[{\"tag\":\"출근용\",\"evidence\":null}]}";

        assertThat(service.suggest(TOTE))
                .containsExactly(new TagSuggestion("가죽", "겉감 소가죽"), new TagSuggestion("출근용", null));
        JsonNode question = asked.getFirst();
        assertThat(question.path("text").asText()).isEqualTo("클래식 토트백\n겉감 소가죽");
        assertThat(question.path("tags").toString()).contains("방수", "출근용").doesNotContain("저칼로리");
        assertThat(question.path("guessable").toString()).contains("출근용").doesNotContain("방수");
    }

    @Test
    @DisplayName("T-123 언어 모델이 지어낸 사실과 목록에 없는 태그는 버린다")
    void dropsMadeUp() {
        reply =
                """
                {"tags":[{"tag":"방수","evidence":"방수 원단"},{"tag":"튼튼한","evidence":null},
                         {"tag":"인생가방","evidence":"클래식 토트백"}]}
                """;

        assertThat(service.suggest(TOTE)).containsExactly(new TagSuggestion("가죽", "겉감 소가죽"));
    }

    @Test
    @DisplayName("T-123 사전으로 세 개가 차면 언어 모델을 부르지 않는다")
    void doesNotAskWhenFull() {
        ProductText full = new ProductText("등산용 방수 초경량 접이식 배낭", null, null, null, List.of());

        assertThat(service.suggest(full)).hasSize(3).noneMatch(TagSuggestion::isGuess);
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("T-123 근거가 있는 것을 짐작보다 앞에 둔다")
    void putsEvidenceFirst() {
        reply =
                """
                {"tags":[{"tag":"선물용","evidence":null},{"tag":"출근용","evidence":null},
                         {"tag":"튼튼한","evidence":"소가죽"}]}
                """;

        assertThat(service.suggest(TOTE))
                .extracting(TagSuggestion::tag)
                .containsExactly("가죽", "튼튼한", "선물용");
    }

    @Test
    @DisplayName("T-124 언어 모델이 멈추거나 이상한 답을 주면 사전으로 찾은 것만 권한다")
    void survivesFailure() {
        List<TagSuggestion> onlyDictionary = List.of(new TagSuggestion("가죽", "겉감 소가죽"));

        for (String broken : List.of("", "{}", "not json", "{\"tags\":[{\"tag\":null}]}")) {
            reply = broken;
            assertThat(service.suggest(TOTE)).as(broken).isEqualTo(onlyDictionary);
        }
        status = 503;
        reply = "{}";
        assertThat(service.suggest(TOTE)).isEqualTo(onlyDictionary);
        server.stop(0);
        assertThat(service.suggest(TOTE)).isEqualTo(onlyDictionary);
        assertThat(serviceFor("").suggest(TOTE)).isEqualTo(onlyDictionary);
    }

    private TagSuggestionService serviceFor(String url) {
        return new TagSuggestionService(
                List.of(dictionary, new AiTagSuggester(url, reader)), vocabulary, reader);
    }
}
