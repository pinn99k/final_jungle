package com.tcomuse.ailine;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.ailine.LineResult.Outcome;
import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.auth.Role;
import com.tcomuse.chat.ProfanityFilter;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
@Import(AiLineFilterTest.FakeWords.class)
@ExtendWith(OutputCaptureExtension.class)
class AiLineFilterTest {

    /** 욕설 대신 지어낸 말로 막아 본다. */
    @TestConfiguration(proxyBeanMethods = false)
    static class FakeWords {

        @Bean
        @Primary
        ProfanityFilter fakeProfanityFilter() {
            return new ProfanityFilter("speech/fake-profanity.yml");
        }
    }

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private AiLineFilter filter;
    @Autowired private JdbcClient jdbc;

    private Product vest;
    private long broadcastId;

    @BeforeEach
    void open() {
        vest = fixtures.searchable("패딩", "네이비", 45_000, 3);
        jdbc.sql(
                        """
                        UPDATE products SET material = '겉감 나일론 100%, 안감 폴리에스터 100%',
                            details = '{"filling": "오리 솜털 80%, 깃털 20%", "waterproof": "생활 방수",
                                "weight": {"value": 420, "unit": "g"}}'
                        WHERE id = :id
                        """)
                .param("id", vest.id())
                .update();
        broadcastId = fixtures.liveBroadcast(Instant.now(), vest).getId();
    }

    @Test
    @DisplayName("T-365-1 욕설 목록에 있는 말은 막고, 어긋난 정보의 이름은 비운다")
    void profanity() {
        assertThat(say("이런 뿡빵 같으니")).isEqualTo(blocked(Reason.PROFANITY, null));
    }

    @Test
    @DisplayName("T-365-4 기획서의 예: 오리털 상품에 거위털이라고 하면 막고, 다른 칸의 이름을 알린다")
    void anotherFilling() {
        assertThat(say("네, 거위털이에요.", fact("충전재"))).isEqualTo(blocked(Reason.MISMATCH, fact("충전재")));
        assertThat(say("네, 오리털이에요.", fact("충전재"))).isEqualTo(LineResult.PASSED);
    }

    @Test
    @DisplayName("T-365-6 기획서의 예: 인사는 근거가 없어도 통과한다")
    void greeting() {
        assertThat(say("와 주셔서 고마워요.")).isEqualTo(LineResult.PASSED);
        assertThat(filter.check(line(null, "script", "와 주셔서 고마워요."))).isEqualTo(LineResult.PASSED);
    }

    @Test
    @DisplayName("T-365-6 숫자나 상품 정보를 말하면서 근거의 이름이 없으면 막는다")
    void statementsNeedFacts() {
        assertThat(say("45,000원이에요.", fact("price"))).isEqualTo(LineResult.PASSED);
        assertThat(say("45,000원이에요.")).isEqualTo(blocked(Reason.UNSUPPORTED, null));
        assertThat(say("오리털이에요.")).isEqualTo(blocked(Reason.UNSUPPORTED, null));
    }

    @Test
    @DisplayName("T-365-5 가격과 재고는 말하는 순간의 값과 견준다")
    void currentPriceAndStock() {
        assertThat(say("지금 45,000원에 구매하실 수 있어요.", fact("price"), fact("stock")))
                .isEqualTo(LineResult.PASSED);

        fixtures.changePrice(vest, 39_000);
        assertThat(say("가격은 45,000원이에요.", fact("price")))
                .isEqualTo(blocked(Reason.MISMATCH, fact("price")));

        jdbc.sql("UPDATE product_options SET stock = 0 WHERE id = :id")
                .param("id", vest.optionId())
                .update();
        assertThat(say("지금 구매하실 수 있어요.", fact("stock")))
                .isEqualTo(blocked(Reason.MISMATCH, fact("stock")));
    }

    static Stream<Named> unknown() {
        Map<String, String> noAnswer = new HashMap<>();
        noAnswer.put("q1", null);
        return Stream.of(
                new Named("모르는 상황 값", (t, l) -> t.line(l, "rehearsal", "반가워요.")),
                new Named("상황 값이 없음", (t, l) -> t.line(l, null, "반가워요.")),
                new Named("빈 글", (t, l) -> t.line(l, "live", "  ")),
                new Named("글이 없음", (t, l) -> t.line(l, "live", null)),
                new Named("너무 긴 글", (t, l) -> t.line(l, "live", "가".repeat(501))),
                new Named("없는 상품", (t, l) -> t.line(Long.MAX_VALUE, "live", "반가워요.")),
                new Named(
                        "이 방송에 담지 않은 상품",
                        (t, l) -> t.line(t.fixtures.product(1_000, 1).id(), "live", "반가워요.")),
                new Named(
                        "다른 방송에만 담은 상품과 막을 말",
                        (t, l) -> {
                            Product other = t.fixtures.product(1_000, 1);
                            t.fixtures.liveBroadcast(Instant.now(), other);
                            return t.line(other.id(), "live", "뿡빵 여러분");
                        }),
                new Named(
                        "없는 방송",
                        (t, l) -> new AiLine(Long.MAX_VALUE, null, "live", "반가워요.", null, null)),
                new Named("모르는 근거", (t, l) -> t.line(l, "live", "반가워요.", "p" + l + ".없는 칸")),
                new Named("다른 상품의 근거", (t, l) -> t.line(l, "live", "반가워요.", "p0.price")),
                new Named("답이 없는 질문", (t, l) -> t.line(l, "live", "반가워요.", "q1")),
                new Named("이름이 빈 근거", (t, l) -> t.line(l, "live", "반가워요.", (String) null)),
                new Named(
                        "빈 답",
                        (t, l) ->
                                new AiLine(
                                        t.broadcastId,
                                        l,
                                        "live",
                                        "반가워요.",
                                        List.of("q1"),
                                        noAnswer)),
                new Named("아무것도 없음", (t, l) -> null),
                new Named("막았지만 저장하지 못함", (t, l) -> t.line(l, "live", "뿡빵 \0")));
    }

    @ParameterizedTest(name = "T-365-7 통과가 아니라 확인 못 함이다: {0}")
    @MethodSource("unknown")
    void unchecked(Named unknown) {
        assertThat(filter.check(unknown.line.apply(this, vest.id())))
                .isEqualTo(LineResult.UNCHECKED);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM blocked_lines WHERE broadcast_id = :id")
                                .param("id", broadcastId)
                                .query(Integer.class)
                                .single())
                .isZero();
    }

    @Test
    @DisplayName("T-365-7 상품 정보를 읽다가 오류가 나면 확인 못 함이고, 로그에 문장이 없다")
    void brokenProduct(CapturedOutput output) {
        jdbc.sql("UPDATE products SET details = '[]' WHERE id = :id")
                .param("id", vest.id())
                .update();

        assertThat(say("오늘도 반가워요.")).isEqualTo(LineResult.UNCHECKED);
        assertThat(say("뿡빵 \0")).isEqualTo(LineResult.UNCHECKED);
        assertThat(output).contains("AI가 할 말을 확인하지 못했다").doesNotContain("반가워요", "뿡빵");
    }

    @Test
    @DisplayName("T-365-8 막은 말을 까닭과 함께 남기고, 통과한 말은 남기지 않는다. 로그에는 번호와 까닭만 있다")
    void keepsBlockedLines(CapturedOutput output) {
        say("와 주셔서 고마워요.");
        say("네, 거위털이에요.", fact("충전재"));
        filter.check(line(null, "script", "뿡빵 여러분"));

        JsonNode lines = Browser.as(port, vest.companyId()).get(path()).data();

        assertThat(lines).hasSize(2);
        JsonNode goose = lines.path(0);
        assertThat(goose.path("productId").asLong()).isEqualTo(vest.id());
        assertThat(goose.path("text").asText()).isEqualTo("네, 거위털이에요.");
        assertThat(goose.path("stage").asInt()).isEqualTo(1);
        assertThat(goose.path("reason").asText()).isEqualTo("MISMATCH");
        assertThat(goose.path("fact").asText()).isEqualTo(fact("충전재"));
        assertThat(Instant.parse(goose.path("createdAt").asText())).isBefore(Instant.now());
        assertThat(lines.path(1).path("productId").isNull()).isTrue();
        assertThat(lines.path(1).path("reason").asText()).isEqualTo("PROFANITY");
        assertThat(lines.path(1).path("fact").isNull()).isTrue();
        assertThat(output)
                .contains("AI가 할 말을 막았다: " + goose.path("id").asLong() + "번, MISMATCH")
                .doesNotContain("거위털", "뿡빵");
    }

    @Test
    @DisplayName("T-365-9 기업은 자기 방송의 것만, 운영자는 모두 읽고, 다른 사람은 읽지 못한다")
    void onlyOwnerAndAdmin() {
        say("네, 거위털이에요.", fact("충전재"));

        assertThat(as(Role.ADMIN).get(path()).data()).hasSize(1);

        Answer other = as(Role.COMPANY).get(path());
        assertThat(other.status()).isEqualTo(404);
        assertThat(other.errorCode()).isEqualTo("NOT_FOUND");
        assertThat(as(Role.SHOWHOST).get(path()).status()).isEqualTo(403);
        assertThat(as(Role.BUYER).get(path()).status()).isEqualTo(403);
        assertThat(Browser.visit(port).get(path()).status()).isEqualTo(401);
        assertThat(as(Role.ADMIN).get("/api/broadcasts/999999999/blocked-lines").status())
                .isEqualTo(404);
    }

    record Named(String name, BiFunction<AiLineFilterTest, Long, AiLine> line) {

        @Override
        public String toString() {
            return name;
        }
    }

    private LineResult say(String text, String... facts) {
        return filter.check(line(vest.id(), "live", text, facts));
    }

    private AiLine line(Long productId, String situation, String text, String... facts) {
        return new AiLine(broadcastId, productId, situation, text, Arrays.asList(facts), Map.of());
    }

    private String fact(String name) {
        return "p" + vest.id() + "." + name;
    }

    private static LineResult blocked(Reason reason, String fact) {
        return new LineResult(Outcome.BLOCK, 1, reason, fact);
    }

    private Browser as(Role role) {
        return Browser.as(port, fixtures.member(role));
    }

    private String path() {
        return "/api/broadcasts/" + broadcastId + "/blocked-lines";
    }
}
