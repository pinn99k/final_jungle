package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.SearchResponse.Match;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 진짜 모델 대신, 정해 둔 숫자를 돌려주는 가짜 ai-engine으로 본다. */
@IntegrationTest
class SimilarKindsTest {

    /** 우산은 (1, 0, 0), 나머지 종류는 (0, 0, 1)이다. 첫 숫자가 우산과의 유사도가 된다. */
    private static final Map<String, float[]> VECTORS =
            Map.of(
                    "우산", new float[] {1, 0, 0},
                    "비가리개", new float[] {0.76f, 0.65f, 0},
                    "비를 가리는 것", new float[] {0.76f, 0.65f, 0},
                    "비막이", new float[] {0.72f, 0.69f, 0},
                    "비구경", new float[] {0.69f, 0.72f, 0},
                    "비 맞는 우산꽂이대", new float[] {0.9f, 0.43f, 0},
                    "경추베개", new float[] {0, 0, -1},
                    "목을 괴는 것", new float[] {0, 0.6f, -0.8f});

    private static final float[] OTHER = {0, 0, 1};

    @Autowired private JdbcClient jdbc;
    @Autowired private SearchVocabulary vocabulary;
    @Autowired private AnswerWords answers;
    @Autowired private ProductSearchQuery query;
    @Autowired private SearchLogStore logs;
    @Autowired private Fixtures fixtures;

    private final List<List<String>> asked = new ArrayList<>();
    private volatile String model = "fake-1";
    private volatile String modelWhileFilling;
    private volatile long delayMs;
    private HttpServer server;
    private SimilarKinds similarKinds;
    private SearchService service;

    @BeforeEach
    void start() throws IOException {
        ObjectMapper json = new ObjectMapper();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext(
                "/embeddings",
                exchange -> {
                    List<String> texts = new ArrayList<>();
                    json.readTree(exchange.getRequestBody())
                            .path("texts")
                            .forEach(text -> texts.add(text.asText()));
                    asked.add(texts);
                    sleep(delayMs);
                    byte[] body =
                            json.writeValueAsBytes(
                                    Map.of(
                                            "model",
                                            texts.isEmpty() || modelWhileFilling == null
                                                    ? model
                                                    : modelWhileFilling,
                                            "vectors",
                                            texts.stream()
                                                    .map(text -> VECTORS.getOrDefault(text, OTHER))
                                                    .toList()));
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        similarKinds =
                new SimilarKinds(
                        jdbc, new AiEngine("http://127.0.0.1:" + server.getAddress().getPort()));
        service = new SearchService(vocabulary, answers, query, similarKinds, logs);
        similarKinds.fillAndLoad();
        asked.clear();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    @DisplayName("T-68 사전에 없는 말은 비슷한 종류로 찾고, 얼마나 비슷한지에 따라 방송을 튼다")
    void findsSimilarKind() {
        Product umbrella = fixtures.searchable("우산", null, 10_000, 1);
        fixtures.liveBroadcast(java.time.Instant.now(), umbrella);

        SearchResponse sure = service.search("비를 가리는 것", Place.START);
        assertThat(sure.match()).isEqualTo(Match.SIMILAR);
        assertThat(sure.live().product().id()).isEqualTo(umbrella.id());
        assertThat(sure.products().getFirst().reason()).isEqualTo("찾는 것과 비슷한 우산이에요.");

        SearchResponse oneWord = service.search("비가리개", Place.START);
        assertThat(oneWord.live()).as("똑같이 비슷해도 낱말 하나").isNull();
        assertThat(oneWord.products()).isNotEmpty();

        SearchResponse possible = service.search("비막이", Place.START);
        assertThat(possible.live()).isNull();
        assertThat(possible.products()).isNotEmpty();

        assertThat(service.search("비구경", Place.START).match()).isEqualTo(Match.NONE);

        SearchResponse partOf = service.search("비 맞는 우산꽂이대", Place.START);
        assertThat(partOf.live()).as("우산에 딸린 물건").isNull();
        assertThat(partOf.products()).isNotEmpty();

        asked.clear();
        assertThat(service.search("우산", Place.START).match()).isEqualTo(Match.EXACT);
        assertThat(asked).as("사전에 있는 말").isEmpty();
    }

    @Test
    @DisplayName("T-68 비슷한 종류에 색이나 가격이 맞는 것이 없으면 그 종류를 목록으로만 준다")
    void relaxesSimilarKind() {
        Product umbrella = fixtures.searchable("우산", "흰색", 300_000, 1);
        fixtures.liveBroadcast(java.time.Instant.now(), umbrella);

        SearchResponse found = service.search("검은색 비가리개 10만원 이하", Place.START);

        assertThat(found.match()).isEqualTo(Match.SIMILAR);
        assertThat(found.live()).isNull();
        assertThat(found.products()).extracting(SearchResponse.Product::id).contains(umbrella.id());

        SearchResponse excluded = service.search("흰색 말고 검은색 비가리개 10만원 이하", Place.START);
        assertThat(excluded.live()).isNull();
        assertThat(excluded.products())
                .as("빼 달라고 한 색")
                .extracting(SearchResponse.Product::id)
                .doesNotContain(umbrella.id());
    }

    @Test
    @DisplayName("T-68 종류의 일부와 비슷하면 그것을 파는 방송만 튼다")
    void playsOnlySimilarNarrowKind() {
        Product pillow = fixtures.searchable("베개", null, 10_000, 1);
        fixtures.liveBroadcast(java.time.Instant.now(), pillow);
        SearchResponse other = service.search("목을 괴는 것", Place.START);
        assertThat(other.match()).isEqualTo(Match.SIMILAR);
        assertThat(other.live()).isNull();

        Product neck = fixtures.searchable("베개", null, 10_000, 1, "경추베개");
        fixtures.liveBroadcast(java.time.Instant.now(), neck);
        assertThat(service.search("목을 괴는 것", Place.START).live().product().id())
                .isEqualTo(neck.id());
    }

    @Test
    @DisplayName("T-68 새로 넣은 말과 모델이 바뀐 말의 임베딩만 다시 만든다")
    void fillsOnlyMissing() {
        similarKinds.fillAndLoad();
        assertThat(asked).as("빈 요청으로 모델 이름만 묻는다").containsExactly(List.of());

        jdbc.sql(
                        """
                        INSERT INTO search_words (word, meaning, kind_id, domain)
                        SELECT '비막이', 'KIND', id, domain FROM product_kinds WHERE name = '우산'
                        """)
                .update();
        similarKinds.fillAndLoad();
        assertThat(asked).contains(List.of("비막이"));
        jdbc.sql("DELETE FROM search_words WHERE word = '비막이'").update();

        model = "fake-2";
        similarKinds.fillAndLoad();
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT count(*) FROM search_words
                                        WHERE meaning = 'KIND' AND embedding_model IS DISTINCT FROM 'fake-2'
                                        """)
                                .query(Integer.class)
                                .single())
                .isZero();
    }

    @Test
    @DisplayName("T-68 채우는 중에 모델이 바뀌면 멈추고 다음에 다시 한다")
    void stopsWhenModelChangesWhileFilling() {
        model = "fake-3";
        modelWhileFilling = "fake-4";
        similarKinds.fillAndLoad();
        assertThat(asked).as("모델 이름 묻기와 첫 묶음").hasSize(2);
    }

    @Test
    @DisplayName("T-69 ai-engine 주소의 끝에 '/'가 있어도 부른다")
    void acceptsTrailingSlash() {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";

        assertThat(new AiEngine(url).embedForSearch("우산").vectors()).hasSize(1);
    }

    @Test
    @DisplayName("T-69 ai-engine이 늦거나 꺼지거나 모델이 달라도 태그로 찾기는 된다")
    void worksWithoutAiEngine() {
        Product umbrella = fixtures.searchable("우산", null, 10_000, 1, "휴대용");

        delayMs = 5_000;
        long started = System.nanoTime();
        assertThat(service.search("비가리개", Place.START).match()).isEqualTo(Match.NONE);
        assertThat((System.nanoTime() - started) / 1_000_000).as("기다린 시간(ms)").isLessThan(2_000);
        assertThat(service.search("휴대용 우산", Place.START).products().getFirst().id())
                .isEqualTo(umbrella.id());

        delayMs = 0;
        model = "fake-9";
        assertThat(service.search("비가리개", Place.START).match()).isEqualTo(Match.NONE);

        server.stop(0);
        assertThat(service.search("비가리개", Place.START).match()).isEqualTo(Match.NONE);
        assertThat(service.search("휴대용 우산", Place.START).match()).isEqualTo(Match.EXACT);
    }

    @Test
    @DisplayName("T-277-4 비슷한 종류를 이어서 볼 때 ai-engine이 늦으면, 상품이 더 없다고 하지 않고 실패로 답한다")
    void failsInsteadOfEndingWhenAiEngineIsLate() {
        for (int i = 0; i <= ProductSearchQuery.PAGE_SIZE; i++) {
            fixtures.searchable("우산", null, 10_000, 1);
        }
        Place next = Place.read(service.search("비가리개", Place.START).next());

        delayMs = 5_000;
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.search("비가리개", next))
                .satisfies(e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));

        delayMs = 0;
        assertThat(service.search("비가리개", next).products()).isNotEmpty();
    }

    @Test
    @DisplayName("T-277-4 비슷한 종류에서 색이 맞던 것이 사라져도, 이어서 볼 때 색이 다른 것으로 넘어가지 않는다")
    void neverRelaxesWhileContinuing() {
        Product last = fixtures.searchable("우산", "보라색", 10_000, 1);
        for (int i = 0; i < ProductSearchQuery.PAGE_SIZE; i++) {
            fixtures.searchable("우산", "보라색", 10_000, 1);
            fixtures.searchable("우산", "검은색", 10_000, 1);
        }
        Place next = Place.read(service.search("보라색 비가리개", Place.START).next());
        assertThat(service.search("보라색 비가리개", next).products())
                .extracting(SearchResponse.Product::id)
                .containsExactly(last.id());

        jdbc.sql("UPDATE products SET colors = '{검은색}' WHERE id = :id")
                .param("id", last.id())
                .update();
        assertThat(service.search("보라색 비가리개", next).products()).isEmpty();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
