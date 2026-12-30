package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.auth.Role;
import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.product.ProductFaqStore;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 진짜 ai-engine 대신, 정해 둔 답을 주는 서버로 본다. */
@IntegrationTest
class AiScriptWorkerTest {

    private static final String PATH = "/api/ai-broadcasts";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private AiBroadcastStore store;
    @Autowired private BroadcastRepository broadcasts;
    @Autowired private BroadcastProductStore products;
    @Autowired private ProductCatalogQuery catalog;
    @Autowired private ProductFaqStore faqs;
    @Autowired private AiTrendQuery trends;
    @Autowired private ObjectMapper json;

    private final List<JsonNode> asked = new CopyOnWriteArrayList<>();
    private volatile String answer;

    /** answer가 없을 때 주는 상태. */
    private volatile int failure = 502;

    /** 가짜 ai-engine이 답하기 바로 앞에 일어나는 일. */
    private volatile Runnable whileAsking = () -> {};

    private HttpServer server;
    private AiScriptWorker worker;

    private Browser company;
    private long companyId;
    private long padding;
    private long knit;
    private long id;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/scripts",
                exchange -> {
                    asked.add(json.readTree(exchange.getRequestBody()));
                    whileAsking.run();
                    byte[] body = (answer == null ? "" : answer).getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(answer == null ? failure : 200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        worker = workerFor("http://127.0.0.1:" + server.getAddress().getPort());
        // 다른 시험이 맡긴 방송을 집지 않게 한다.
        jdbc.sql("UPDATE ai_broadcasts SET next_try_at = now() + interval '1 day'").update();

        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
        padding = product("덕다운 롱패딩", 129_000, "{\"thickness\": \"보통\"}");
        knit = product("균일가 9,900원 니트", 9_900, "{}");
        id = entrusted();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    @DisplayName("T-322-11 AI가 상품을 읽고 묻고, 답까지 보고 쓴 대본이 확인을 기다린다")
    void asksAndWrites() {
        answer = questions();
        worker.workOnce();

        JsonNode asking = broadcast();
        assertThat(asking.path("step").asText()).isEqualTo("ASKING");
        assertThat(asking.at("/questions/0/id").asText()).isEqualTo("q1");
        assertThat(asking.at("/questions/0/productId").asLong()).isEqualTo(padding);
        JsonNode sent = asked.getFirst();
        assertThat(sent.path("company").asText()).isEqualTo(Fixtures.nicknameOf(companyId));
        assertThat(sent.at("/products/0/name").asText()).isEqualTo("덕다운 롱패딩");
        assertThat(sent.at("/products/0/kind").asText()).isEqualTo("패딩");
        assertThat(sent.at("/products/0/features").findValuesAsText("label")).contains("두께");
        assertThat(sent.toString()).as("재고는 보내지 않는다").doesNotContain("stock");
        assertThat(sent.at("/products/0/blanks").findValuesAsText("label"))
                .contains("방수")
                .doesNotContain("두께");

        worker.workOnce();
        assertThat(asked).as("기업이 답하기 전에는 부르지 않는다").hasSize(1);
        reply("네, 뗄 수 있어요.");
        // q2는 기업이 비워 둔 질문이다.
        answer = script("{가격}이에요.", "p%d.두께\", \"q1\", \"q2".formatted(padding));
        worker.workOnce();

        assertThat(asked.getLast().at("/answers/0/answer").asText()).isEqualTo("네, 뗄 수 있어요.");
        JsonNode written = broadcast();
        assertThat(written.path("step").asText()).isEqualTo("REVIEWING");
        assertThat(written.at("/script/basic").asBoolean()).isFalse();
        assertThat(written.at("/script/stories").findValuesAsText("id"))
                .containsExactly("s1", "s2", "s3", "s4", "s5", "s6", "s7");
        assertThat(json.convertValue(written.at("/script/stories/1/facts"), String[].class))
                .as("비워 둔 질문은 근거로 남기지 않는다")
                .containsExactly("p%d.두께".formatted(padding), "q1");
        assertThat(retry().errorCode()).as("AI가 쓴 대본").isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-322-12 AI가 답하지 않으면 늦어진다고 알리고 다시 시키고, 세 번 실패하면 상품 정보로 채운 대본을 준다")
    void givesBasicScript() {
        worker.workOnce();
        assertThat(broadcast().path("late").asBoolean()).isTrue();
        assertThat(broadcast().path("step").asText()).isEqualTo("READING");
        worker.workOnce();
        assertThat(asked).as("쉬는 동안에는 부르지 않는다").hasSize(1);
        workUntilBasic();

        JsonNode asking = broadcast();
        assertThat(asked).hasSize(3);
        assertThat(asking.path("late").asBoolean()).isFalse();
        assertThat(asking.path("step").asText()).isEqualTo("ASKING");
        assertThat(asking.path("questions").findValuesAsText("question"))
                .contains("핏은 어떻게 되나요? (슬림, 기본, 오버핏)", "주문하면 언제 보내 주시나요?");
        assertThat(asking.path("questions"))
                .as("이미 적은 것은 묻지 않는다")
                .noneMatch(question ->
                        question.path("productId").asLong() == padding
                                && question.path("question").asText().contains("두께"));
        reply("3만원 넘으면 무료예요.");
        worker.workOnce();
        workUntilBasic();

        JsonNode written = broadcast();
        assertThat(written.path("step").asText()).isEqualTo("REVIEWING");
        assertThat(written.at("/script/basic").asBoolean()).isTrue();
        String all = written.path("script").toString();
        assertThat(all)
                .contains(
                        Fixtures.nicknameOf(companyId),
                        "덕다운 롱패딩, 가격은 {가격}이에요.",
                        "두께는 보통, 이렇게 적혀 있어요.")
                .as("금액은 대본에 적지 않는다")
                .doesNotContain("9,900원", "3만원", "129,000");
        for (long product : List.of(padding, knit)) {
            assertThat(stories(written))
                    .anyMatch(story ->
                            story.path("productId").asLong() == product
                                    && story.path("must").toString().contains("price"));
        }
        assertThat(
                        company.post(
                                        PATH + "/" + id + "/approval",
                                        Map.of("startsAt", tomorrow().toString()))
                                .data()
                                .path("step")
                                .asText())
                .as("기본 대본으로도 승인할 수 있다")
                .isEqualTo("APPROVED");
        assertThat(retry().errorCode()).as("승인한 뒤").isEqualTo("INVALID_STATE");
    }

    @Test
    @DisplayName("T-322-29 대본을 쓸 모델이 없는 서버이면 기다리지 않고 기본 대본을 준다")
    void givesBasicAtOnceWithoutModel() {
        failure = 503;
        worker.workOnce();
        assertThat(broadcast().path("step").asText()).isEqualTo("ASKING");
        reply(null);
        worker.workOnce();
        assertThat(broadcast().at("/script/basic").asBoolean()).isTrue();
        assertThat(asked).as("단계마다 한 번만 부른다").hasSize(2);
    }

    @Test
    @DisplayName("T-322-30 상점 이름에 금액이 있어도 기본 대본은 AI라고 밝힌다")
    void saysAiWhateverTheShopIsCalled() {
        jdbc.sql("UPDATE members SET nickname = :name WHERE id = :id")
                .param("name", "3만원샵" + companyId)
                .param("id", companyId)
                .update();
        noAi();
        assertThat(stories(broadcast()))
                .anyMatch(story ->
                        story.path("must").toString().contains("ai")
                                && story.path("examples").toString().contains("AI예요"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[마지막 1개] 니트", "[재고 2개] 니트", "니트 9,900원 균일가"})
    @DisplayName("T-322-37 상품 이름에 금액이나 남은 수량이 있어도 기본 대본은 가격을 말한다 (R-405)")
    void saysPriceWhateverTheProductIsCalled(String name) {
        jdbc.sql("UPDATE products SET name = :name WHERE id = :id")
                .param("name", name)
                .param("id", knit)
                .update();
        noAi();
        assertThat(stories(broadcast()))
                .anyMatch(story ->
                        story.path("productId").asLong() == knit
                                && story.path("must").toString().contains("price"))
                .noneMatch(story -> story.path("examples").toString().contains(name));
    }

    @Test
    @DisplayName("T-322-34 품절처럼 방송 중에 생기는 일의 말을 대본에 넣고, AI가 못 쓴 것은 정해 둔 말로 채운다")
    void writesEventLines() {
        noAi();
        JsonNode basic = broadcast();
        assertThat(events(basic))
                .containsOnlyKeys("SOLD_OUT", "LOW_STOCK", "ORDER_RUSH", "VIEWERS_UP");
        assertThat(events(basic).values()).allMatch(lines -> lines.size() == 5);
        assertThat(AiEvent.values())
                .as("정해 둔 말도 기업이 고칠 때와 같은 규칙을 지킨다")
                .allMatch(event -> {
                    AiScript.Story story = event.story("s1", event.basic());
                    return story.problemWith(event.basic()).isEmpty();
                });

        retry();
        answer =
                script("{가격}이에요.", "p%d.name".formatted(padding))
                        .replaceFirst(
                                "\\]}\\s*$",
                                """
                                ], "events": [
                                  {"event": "SOLD_OUT",
                                   "examples": ["{상품}이 다 나갔어요.", "{남은 수량}개 남았어요."]},
                                  {"event": "LOW_STOCK", "examples": ["3개 남았어요."]},
                                  {"event": "VIEWERS_UP",
                                   "examples": ["하나", "둘", "셋", "넷", "다섯", "여섯"]}]}
                                """);
        worker.workOnce();

        JsonNode written = broadcast();
        assertThat(written.at("/script/basic").asBoolean()).isFalse();
        assertThat(events(written))
                .as("쓸 수 없는 빈칸이 든 말은 뺀다")
                .containsEntry("SOLD_OUT", List.of("{상품}이 다 나갔어요."))
                .as("숫자를 적은 말뿐이면 정해 둔 말")
                .containsEntry("LOW_STOCK", events(basic).get("LOW_STOCK"))
                .as("AI가 빠뜨린 일")
                .containsEntry("ORDER_RUSH", events(basic).get("ORDER_RUSH"))
                .containsEntry("VIEWERS_UP", List.of("하나", "둘", "셋", "넷", "다섯"));
    }

    @Test
    @DisplayName("T-322-13 기본 대본을 받은 기업이 AI에게 다시 쓰게 한다")
    void retries() {
        noAi();
        assertThat(broadcast().at("/script/basic").asBoolean()).isTrue();

        assertThat(retry().data().path("step").asText()).isEqualTo("WRITING");
        assertThat(retry().status()).as("두 번 눌러도").isEqualTo(200);
        answer = script("{가격}이에요.", "p%d.name".formatted(padding));
        worker.workOnce();

        assertThat(broadcast().at("/script/basic").asBoolean()).isFalse();
        assertThat(asked).hasSize(1);
        Browser other = Browser.as(port, fixtures.member(Role.COMPANY));
        assertThat(other.post(PATH + "/" + id + "/retry").status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-322-14 상품 정보와 맞지 않는 AI의 대본은 버린다")
    void rejectsWrongScripts() {
        noAi();
        String name = "p%d.name".formatted(padding);
        Map<String, String> wrong =
                Map.of(
                        "숫자로 적은 가격", script("오늘만 99,000원이에요.", name),
                        "없는 근거", script("{가격}이에요.", "p%d.필파워".formatted(padding)),
                        "남의 상품", script("{가격}이에요.", name).replace("null", "1"),
                        "가격을 말하지 않는 상품", script("{가격}이에요.", name).replace("price", "size"),
                        "AI라고 밝히지 않음", script("{가격}이에요.", name).replace("\"ai\"", "\"size\""),
                        "빠진 칸", "{\"plan\": \"가벼운 것부터\"}",
                        "다른 모양", "[]");

        wrong.forEach((why, script) -> {
            retry();
            answer = script;
            worker.workOnce();
            JsonNode after = broadcast();
            assertThat(after.path("step").asText()).as(why).isEqualTo("WRITING");
            assertThat(after.path("late").asBoolean()).as(why).isTrue();
            workUntilBasic();
            assertThat(broadcast().at("/script/basic").asBoolean()).as(why).isTrue();
        });
    }

    @Test
    @DisplayName("T-322-15 서버가 여럿이어도 한 방송은 한 번만 맡기고, 일하던 서버가 꺼지면 다시 맡긴다")
    void claimsOnce() {
        Instant now = Instant.now();
        Instant until = now.plusSeconds(60);
        List<CompletableFuture<Optional<AiBroadcast>>> servers =
                IntStream.range(0, 8)
                        .mapToObj(i -> CompletableFuture.supplyAsync(() -> store.claim(now, until)))
                        .toList();

        assertThat(servers.stream().map(CompletableFuture::join).filter(Optional::isPresent))
                .hasSize(1);
        assertThat(store.claim(until.minusSeconds(1), until)).isEmpty();
        assertThat(store.claim(until.plusSeconds(1), until.plusSeconds(60)))
                .get()
                .extracting(AiBroadcast::broadcastId)
                .isEqualTo(id);
    }

    @Test
    @DisplayName("T-322-16 AI가 물을 것이 없다고 하면 답을 기다리지 않고 대본을 쓴다")
    void skipsAsking() {
        answer = "{\"questions\": []}";
        worker.workOnce();
        assertThat(broadcast().path("step").asText()).isEqualTo("WRITING");
        answer = script("{가격}이에요.", "p%d.price".formatted(padding));
        worker.workOnce();
        assertThat(broadcast().path("step").asText()).isEqualTo("REVIEWING");
    }

    @Test
    @DisplayName("T-322-19 요즘 이 종류를 얼마나 찾고 이 상품을 얼마나 샀는지 세어 AI에게 보내고, 확인 화면에 출처와 함께 보인다")
    void countsTrends() {
        jdbc.sql("DELETE FROM search_logs").update();
        search("따뜻한 패딩", 10, 1);
        search("김민수 010-1234-5678 패딩", 1, 2);
        search("패딩", 3, 8);
        search("패딩", 5, 20);
        search("운동화", 20, 1);
        buy(padding, 10, 1);
        buy(knit, 9, 1);
        buy(knit, 5, 40);

        answer = "{\"questions\": []}";
        worker.workOnce();
        answer = script("{가격}이에요.", "p%d.price".formatted(padding));
        worker.workOnce();

        JsonNode now = broadcast().at("/script/analysis/now");
        assertThat(now.findValuesAsText("say"))
                .containsExactly(
                        "패딩 검색이 7일 동안 11번 있었어요. 그 앞 7일은 3번이에요. 함께 많이 찾은 말: 따뜻한",
                        "덕다운 롱패딩, 30일 동안 10명이 샀어요.");
        assertThat(now.at("/0/source").asText()).startsWith("SALGU 검색, ");
        assertThat(asked.getFirst().path("trends")).as("물어볼 것을 정할 때부터 본다").isEqualTo(now);
        assertThat(asked.toString()).doesNotContain("김민수", "1234");
    }

    @Test
    @DisplayName("T-322-25 대본에는 AI가 정한 순서로 모든 상품이 한 번씩 있고, 모르는 번호는 빠진다")
    void ordersEveryProduct() {
        noAi();
        assertThat(order()).as("기본 대본은 담은 순서").containsExactly(padding, knit);

        retry();
        answer = script("{가격}이에요.", "p%d.name".formatted(padding));
        worker.workOnce();

        assertThat(order()).containsExactly(knit, padding);
    }

    @Test
    @DisplayName("T-322-26 AI가 대본을 쓰는 동안 취소하면 늦게 온 답을 버리고, 다음 방송의 대본을 쓴다")
    void cancelsWhileWriting() {
        whileAsking = () -> assertThat(company.delete(PATH + "/" + id).status()).isEqualTo(200);
        answer = questions();
        worker.workOnce();
        assertThat(company.get(PATH + "/" + id).status()).isEqualTo(404);

        whileAsking = () -> {};
        id = entrusted();
        worker.workOnce();
        assertThat(broadcast().path("step").asText()).isEqualTo("ASKING");
    }

    @Test
    @DisplayName("T-324-1 한 번 답한 것은 다음 방송에서 다시 묻지 않고, 대본의 근거로 쓴다")
    void remembersAnswers() {
        answer = questions();
        worker.workOnce();
        assertThat(broadcast().at("/questions/0/savedAt").isNull()).as("새로 물은 것").isTrue();
        reply("네, 뗄 수 있어요.");
        next(padding, knit);

        // AI가 이미 답한 것을 또 물어도 한 번만 남는다.
        worker.workOnce();

        assertThat(asked.getLast().at("/answers")).as("물을 것을 고를 때부터 AI에게 준다").hasSize(1);
        assertThat(asked.getLast().at("/answers/0/answer").asText()).isEqualTo("네, 뗄 수 있어요.");
        JsonNode asking = broadcast().path("questions");
        assertThat(asking.findValuesAsText("id")).containsExactly("q1", "q2");
        assertThat(asking.findValuesAsText("question"))
                .containsExactly("모자를 뗄 수 있나요?", "언제 보내 주시나요?");
        assertThat(asking.at("/0/answer").asText()).isEqualTo("네, 뗄 수 있어요.");
        assertThat(Instant.parse(asking.at("/0/savedAt").asText())).isBefore(Instant.now());
        assertThat(asking.at("/1/answer").isNull()).as("비워 둔 것은 다시 묻는다").isTrue();

        answerWith();
        answer = script("{가격}이에요.", "q1");
        worker.workOnce();
        assertThat(broadcast().at("/script/stories/1/facts/0").asText()).isEqualTo("q1");
    }

    @Test
    @DisplayName("T-324-2 전에 적은 답을 고치면 다음 방송에도 고친 답을 쓰고, 지우면 쓰지 않는다. 앞에서 맡긴 방송은 그대로다")
    void changesAnswers() {
        answer = questions();
        worker.workOnce();
        answerWith("q1", "네, 뗄 수 있어요.", "q2", "오늘만 바로 보내요.");
        long first = id;
        next(padding, knit);
        answer = "{\"questions\": []}";
        worker.workOnce();

        answerWith("q1", "네, 지퍼로 뗄 수 있어요.", "q2", " ");

        assertThat(broadcast().at("/questions/1/answer").isNull()).as("이 방송에서는 모른다고 한다").isTrue();
        assertThat(
                        company.get(PATH + "/" + first)
                                .data()
                                .path("questions")
                                .findValuesAsText("answer"))
                .containsExactly("네, 뗄 수 있어요.", "오늘만 바로 보내요.");
        next(padding, knit);
        worker.workOnce();
        assertThat(broadcast().path("questions").findValuesAsText("answer"))
                .containsExactly("네, 지퍼로 뗄 수 있어요.");
    }

    @Test
    @DisplayName("T-324-7 지우면 화면에 보인 그 답만 지운다. 다른 상품의 같은 질문과 그사이 고친 답은 남는다")
    void removesOnlyShownAnswer() {
        Instant now = Instant.now();
        faqs.write(companyId, padding, "빨 수 있나요?", "네.", now);
        faqs.write(companyId, knit, "빨 수 있나요?", "손으로만요.", now);
        answer = "{\"questions\": []}";
        next(padding);
        worker.workOnce();
        long first = id;
        next(padding);
        worker.workOnce();
        answerWith("q1", "찬물로 빨 수 있어요.");

        id = first;
        answerWith("q1", null);

        assertThat(faqs.find(companyId, List.of(padding, knit)))
                .extracting(ProductFaqStore.Faq::answer)
                .containsExactly("찬물로 빨 수 있어요.", "손으로만요.");
        next(knit);
        worker.workOnce();
        answerWith("q1", null);
        assertThat(faqs.find(companyId, List.of(padding, knit))).hasSize(1);
    }

    @Test
    @DisplayName("T-324-3 상품에 적은 답은 그 상품의 방송에만, 모든 상품에 적은 답은 그 기업의 모든 방송에 쓴다")
    void keepsAnswersApart() {
        answer = questions();
        worker.workOnce();
        answerWith("q1", "네, 뗄 수 있어요.", "q2", "이틀 안에 보내요.");
        answer = "{\"questions\": []}";

        next(knit);
        worker.workOnce();
        assertThat(broadcast().path("questions").findValuesAsText("answer"))
                .containsExactly("이틀 안에 보내요.");

        long other = fixtures.member(Role.COMPANY);
        assertThat(faqs.find(other, List.of(padding, knit))).as("다른 기업").isEmpty();
    }

    @Test
    @DisplayName("T-324-4 새로 물을 것이 없어도 전에 적은 답이 있으면 한 번 보이고, 그대로 보내면 답이 남는다")
    void showsAnswersOnce() {
        answer = questions();
        worker.workOnce();
        reply("네, 뗄 수 있어요.");
        next(padding);
        answer = "{\"questions\": []}";
        worker.workOnce();
        assertThat(broadcast().path("step").asText()).isEqualTo("ASKING");

        answerWith();

        assertThat(broadcast().path("step").asText()).isEqualTo("WRITING");
        assertThat(broadcast().at("/questions/0/answer").asText()).isEqualTo("네, 뗄 수 있어요.");
        assertThat(faqs.find(companyId, List.of(padding))).hasSize(1);
    }

    @Test
    @DisplayName("T-324-5 AI가 답하지 않을 때도 이미 답한 것은 빼고, 남은 빈칸을 묻는다")
    void basicQuestionsSkipAnswered() {
        AiScriptWorker alone = workerFor("");
        alone.workOnce();
        JsonNode first = broadcast().path("questions");
        reply("슬림이에요.");
        next(padding, knit);
        alone.workOnce();

        JsonNode second = broadcast().path("questions");
        assertThat(second.at("/0/question")).isEqualTo(first.at("/0/question"));
        assertThat(second.at("/0/answer").asText()).isEqualTo("슬림이에요.");
        assertThat(second).as("답한 것 하나와 새로 물을 것").hasSize(first.size() + 1);
        assertThat(second)
                .as("같은 상품에 같은 것은 한 번만")
                .extracting(each -> each.path("productId") + each.path("question").asText())
                .doesNotHaveDuplicates();
    }

    /** 진짜 검색으로 남긴 기록을 며칠 전으로 옮긴다. */
    private void search(String sentence, int times, int daysAgo) {
        for (int i = 0; i < times; i++) {
            String log =
                    company.get(
                                    "/api/search?q="
                                            + URLEncoder.encode(sentence, StandardCharsets.UTF_8))
                            .data()
                            .path("id")
                            .asText();
            jdbc.sql(
                            "UPDATE search_logs SET searched_at = now() - make_interval(days => :days) WHERE id = :id")
                    .param("days", daysAgo)
                    .param("id", UUID.fromString(log))
                    .update();
        }
    }

    /** 서로 다른 손님이 두 개씩 산다. */
    private void buy(long product, int buyers, int daysAgo) {
        for (int i = 0; i < buyers; i++) {
            jdbc.sql(
                            """
                            WITH ordered AS (
                                INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                                VALUES (:buyer, gen_random_uuid(), 2, now() - make_interval(days => :days))
                                RETURNING id)
                            INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity)
                            SELECT ordered.id, o.id, '시험 상품', 1, 2
                            FROM ordered, product_options o WHERE o.product_id = :product
                            """)
                    .param("buyer", fixtures.member(Role.BUYER))
                    .param("days", daysAgo)
                    .param("product", product)
                    .update();
        }
    }

    private AiScriptWorker workerFor(String url) {
        return new AiScriptWorker(
                store, broadcasts, products, catalog, faqs, trends, new AiWriter(url));
    }

    private long product(String name, int price, String details) {
        long product = fixtures.product(companyId, price, 10).id();
        jdbc.sql(
                        """
                        UPDATE products SET name = :name, details = :details::jsonb,
                            kind_id = (SELECT id FROM product_kinds WHERE name = '패딩')
                        WHERE id = :id
                        """)
                .param("name", name)
                .param("details", details)
                .param("id", product)
                .update();
        return product;
    }

    private long entrusted() {
        return entrusted("겨울 옷", padding, knit);
    }

    private long entrusted(String title, long... productIds) {
        return company.post(
                        UUID.randomUUID(),
                        PATH,
                        Map.of(
                                "title", title,
                                "productIds", productIds,
                                "startsAt", tomorrow().toString()))
                .data()
                .path("id")
                .asLong();
    }

    /** AI 없이 기본 대본까지 간다. */
    private void noAi() {
        AiScriptWorker alone = workerFor("");
        alone.workOnce();
        reply(null);
        alone.workOnce();
    }

    private void workUntilBasic() {
        for (int i = 0; i < AiScriptWorker.WAITS.size(); i++) {
            assertThat(broadcast().path("late").asBoolean()).isTrue();
            jdbc.sql("UPDATE ai_broadcasts SET next_try_at = now() WHERE broadcast_id = :id")
                    .param("id", id)
                    .update();
            worker.workOnce();
        }
    }

    /** 첫 질문에만 답한다. */
    private void reply(String first) {
        answerWith("q1", first);
    }

    /** 질문의 번호와 답을 번갈아 적는다. 적지 않은 질문은 보내지 않는다. */
    private void answerWith(String... idsAndAnswers) {
        List<Map<String, Object>> written = new ArrayList<>();
        for (int i = 0; i < idsAndAnswers.length; i += 2) {
            Map<String, Object> one = new HashMap<>();
            one.put("id", idsAndAnswers[i]);
            one.put("answer", idsAndAnswers[i + 1]);
            written.add(one);
        }
        assertThat(company.post(PATH + "/" + id + "/answers", Map.of("answers", written)).status())
                .isEqualTo(200);
    }

    /** 앞의 방송을 두고 새 방송을 맡긴다. */
    private void next(long... productIds) {
        jdbc.sql("UPDATE ai_broadcasts SET next_try_at = now() + interval '1 day'").update();
        id = entrusted("겨울 옷 " + UUID.randomUUID(), productIds);
    }

    private String questions() {
        return """
        {"questions": [{"productId": %d, "question": "모자를 뗄 수 있나요?"},
                       {"productId": null, "question": "언제 보내 주시나요?"}]}
        """
                .formatted(padding);
    }

    /** 롱패딩의 가격 이야기만 말과 근거를 바꿔 본다. */
    private String script(String example, String fact) {
        return """
        {"plan": "따뜻한 것부터", "order": [%d, 5, %d], "worries": ["무겁지 않나"], "stories": [
          {"productId": null, "topic": "인사", "must": ["ai"], "facts": [],
           "when": ["방송을 켰을 때"], "examples": ["저는 AI예요."]},
          {"productId": %d, "topic": "가격", "must": ["price"], "facts": ["%s"],
           "when": ["처음 꺼낼 때"], "examples": ["%s"]},
          {"productId": %d, "topic": "가격", "must": ["price"], "facts": [],
           "when": ["처음 꺼낼 때"], "examples": ["{가격}이에요."]}]}
        """
                .formatted(knit, knit, padding, fact, example, knit);
    }

    private static List<JsonNode> stories(JsonNode broadcast) {
        return StreamSupport.stream(broadcast.at("/script/stories").spliterator(), false).toList();
    }

    /** 일마다 하는 말. 보통 이야기는 뺀다. */
    private static Map<String, List<String>> events(JsonNode broadcast) {
        return stories(broadcast).stream()
                .filter(story -> !story.path("event").isNull())
                .collect(
                        Collectors.toMap(
                                story -> story.path("event").asText(),
                                story ->
                                        StreamSupport.stream(
                                                        story.path("examples").spliterator(), false)
                                                .map(JsonNode::asText)
                                                .toList()));
    }

    private static Instant tomorrow() {
        return Instant.now().plus(Duration.ofHours(25));
    }

    private List<Long> order() {
        return StreamSupport.stream(broadcast().at("/script/analysis/order").spliterator(), false)
                .map(JsonNode::asLong)
                .toList();
    }

    private JsonNode broadcast() {
        return company.get(PATH + "/" + id).data();
    }

    private Answer retry() {
        return company.post(PATH + "/" + id + "/retry");
    }
}
