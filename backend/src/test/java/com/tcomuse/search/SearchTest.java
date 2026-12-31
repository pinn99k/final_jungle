package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.search.Understood.ColorWords;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** DB를 다른 시험과 함께 쓰므로 시험마다 다른 종류의 상품을 만든다. */
@IntegrationTest
class SearchTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private SearchVocabulary vocabulary;

    private Browser visitor;

    @BeforeEach
    void visit() {
        visitor = Browser.visit(port);
    }

    @Test
    @DisplayName("T-63 맞는 방송을 크게 주고, 아래에 많이 맞는 상품부터 이유와 함께 준다")
    void findsBroadcastAndProducts() {
        Product both = fixtures.searchable("텐트", "검은색", 90_000, 1, "가벼운", "캠핑용");
        Product one = fixtures.searchable("텐트", "검은색", 80_000, 1, "캠핑용");
        Product none = fixtures.searchable("텐트", "검은색", 70_000, 1);
        fixtures.searchable("텐트", "흰색", 90_000, 1, "가벼운", "캠핑용");
        Broadcast live = fixtures.liveBroadcast(Instant.now(), both);

        JsonNode found = search("검정 텐트 가볍고 캠핑 갈 때 쓸");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(found.at("/live/product/id").asLong()).isEqualTo(both.id());
        assertThat(ids(found)).containsExactly(both.id(), one.id(), none.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("가벼운, 캠핑용 검은색 텐트예요.");
        assertThat(found.at("/products/0/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(found.at("/products/2/reason").asText()).isEqualTo("찾는 것과 비슷한 검은색 텐트예요.");
        assertThat(found.at("/products/2/similar").asBoolean()).as("말한 것이 하나도 안 맞음").isTrue();
        assertThat(found.at("/products/2/broadcastId").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-64 가격을 넘거나 빼 달라고 한 상품은 나오지 않는다")
    void filtersByPriceAndNegation() {
        Product cheap = fixtures.searchable("랜턴", "빨간색", 50_000, 1);
        Product expensive = fixtures.searchable("랜턴", "파란색", 50_001, 1);

        JsonNode found = search("5만원 이하 랜턴");
        assertThat(ids(found)).containsExactly(cheap.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("랜턴이에요. 가격도 맞아요.");
        assertThat(ids(search("빨간색 말고 랜턴"))).containsExactly(expensive.id());
    }

    @Test
    @DisplayName("T-64 빼 달라고 한 상품의 방송을 틀지 않는다")
    void neverPlaysWhatWasExcluded() {
        Product black = fixtures.searchable("캐리어", "검은색", 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), black);

        JsonNode none = search("검은 캐리어 말고 흰 캐리어");
        assertThat(none.path("live").isNull()).isTrue();
        assertThat(ids(none)).doesNotContain(black.id());

        Product white = fixtures.searchable("캐리어", "흰색", 1_000, 1);
        assertThat(ids(search("검은 캐리어 말고 흰 캐리어"))).containsExactly(white.id());
        assertThat(ids(search("캐리어 말고 흰색"))).doesNotContain(white.id(), black.id());

        Product card = named(fixtures.searchable("지갑", null, 1_000, 1), "가죽 카드지갑");
        Product wallet = named(fixtures.searchable("지갑", null, 1_000, 1), "가죽 장지갑");
        assertThat(ids(search("카드지갑 말고 지갑"))).contains(wallet.id()).doesNotContain(card.id());

        Product hooded = named(fixtures.searchable("조끼", null, 1_000, 1), "후드 조끼");
        fixtures.liveBroadcast(Instant.now(), hooded);
        assertThat(search("후드 없는 조끼").path("live").isNull()).isTrue();
        assertThat(ids(search("후드 없는 조끼"))).doesNotContain(hooded.id());
    }

    @Test
    @DisplayName("T-215-1 T-215-2 싫다고 한 가격의 상품은 나오지 않고 그 방송도 틀지 않는다")
    void neverShowsDislikedPrice() {
        Product cheap = fixtures.searchable("수건", null, 9_000, 1);
        Product middle = fixtures.searchable("수건", null, 55_000, 1);
        Product expensive = fixtures.searchable("수건", null, 150_000, 1);
        fixtures.liveBroadcast(Instant.now(), expensive);

        for (String sentence : List.of("10만원 이상은 싫어 수건", "10만원 이상이 아닌 수건", "수건 10만원 넘으면 안 돼요")) {
            JsonNode found = search(sentence);
            assertThat(ids(found)).as(sentence).containsExactly(middle.id(), cheap.id());
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
        JsonNode band = search("5만원대 말고 수건");
        assertThat(ids(band)).containsExactly(expensive.id(), cheap.id());
        assertThat(band.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(search("5만원대는 싫고 10만원 이하 수건"))).containsExactly(cheap.id());
    }

    @Test
    @DisplayName("T-215-3 T-215-4 싫다고 한 색은 빼고, 두 번 아니라고 한 태그는 찾는다")
    void understandsDislike() {
        Product black = fixtures.searchable("마우스", "검은색", 1_000, 1);
        Product white = fixtures.searchable("마우스", "흰색", 1_000, 1, "무선");
        fixtures.liveBroadcast(Instant.now(), black);

        for (String sentence : List.of("검은색 빼줘 마우스", "마우스 검은색은 별로", "검은색만 아니면 되는 마우스")) {
            JsonNode found = search(sentence);
            assertThat(ids(found)).as(sentence).containsExactly(white.id());
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
        assertThat(ids(search("무선 안 되는 거 말고 마우스")).getFirst()).isEqualTo(white.id());
        assertThat(ids(search("무선 안 되는 마우스"))).containsExactly(black.id());
        assertThat(ids(search("무선 아니어도 되는 마우스"))).containsExactly(black.id(), white.id());
    }

    @Test
    @DisplayName("T-215-6 싫다는 말인지 모르면 비슷한 것이라고 하고 방송을 틀지 않는다")
    void doesNotPromiseWhatMayBeDisliked() {
        fixtures.liveBroadcast(Instant.now(), fixtures.searchable("필통", "파란색", 1_000, 1, "가죽"));

        assertThat(search("파란색 필통").path("match").asText()).isEqualTo("EXACT");
        for (String sentence : List.of("파란색 아니길 바라는 필통", "하늘색 말고 파란색 필통", "우유 안 들어간 필통")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
    }

    @Test
    @DisplayName("T-64 이름에 우유가 없다고 우유 없는 빵이라고 하지 않는다")
    void doesNotPromiseAbsentFood() {
        Product bread = named(fixtures.searchable("빵", null, 1_000, 1), "통밀 캄파뉴");
        fixtures.liveBroadcast(Instant.now(), bread);

        JsonNode found = search("우유 없는 빵");

        assertThat(ids(found)).as("재료를 적지 않아 모르는 것이다").doesNotContain(bread.id());
        assertThat(found.path("match").asText()).isNotEqualTo("EXACT");
        assertThat(found.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-65 종류를 고르지 않은 상품은 이름에 있는 말로 찾는다")
    void findsByNameWithoutKind() {
        Product tie = named(fixtures.searchable(null, null, 1_000, 1), "[정품] 가죽 넥타이");
        Broadcast live = fixtures.liveBroadcast(Instant.now(), tie);

        JsonNode found = search("넥타이");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("상품이에요. 이름에 '넥타이'가 있어요.");
        assertThat(ids(search("정품 넥타이"))).as("괄호 안의 말").containsExactly(tie.id());

        Product chosen = fixtures.searchable("넥타이", null, 1_000, 1);
        assertThat(ids(search("넥타이"))).containsExactly(chosen.id(), tie.id());
    }

    @Test
    @DisplayName("T-65 겹치는 말에서도 종류를 고르지 않은 상품이 종류를 고른 상품보다 앞에 오지 않는다")
    void putsKindlessAfterLikelyKind() {
        Product chosen = fixtures.searchable("쿠션", null, 1_000, 1);
        Product kindless = named(fixtures.searchable("쿠션", null, 1_000, 1), "폭신한 쿠션");
        jdbc.sql("UPDATE products SET kind_id = NULL WHERE id = :id")
                .param("id", kindless.id())
                .update();

        assertThat(ids(search("소파 쿠션"))).containsSubsequence(chosen.id(), kindless.id());
    }

    @Test
    @DisplayName("T-66 방송이 없거나, 끝났거나, 품절이거나, 말한 것과 다르면 목록만 준다")
    void noBroadcastToPlay() {
        Product soldOut = fixtures.searchable("침낭", null, 10_000, 0, "두꺼운");
        fixtures.liveBroadcast(Instant.now(), soldOut);
        Product thin = fixtures.searchable("침낭", null, 10_000, 1, "얇은");
        Broadcast ended = fixtures.liveBroadcast(Instant.now(), thin);
        jdbc.sql(
                        """
                        UPDATE broadcasts SET status = 'ENDED', ended_at = now(), end_reason = 'HOST'
                        WHERE id = :id
                        """)
                .param("id", ended.getId())
                .update();

        JsonNode found = search("침낭");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.path("live").isNull()).isTrue();
        assertThat(ids(found)).as("품절은 살 수 있는 것 뒤").containsExactly(thin.id(), soldOut.id());
        assertThat(found.at("/products/1/soldOut").asBoolean()).isTrue();

        fixtures.liveBroadcast(Instant.now(), thin);
        assertThat(search("침낭").at("/live/product/id").asLong()).isEqualTo(thin.id());
        assertThat(search("두꺼운 침낭").path("live").isNull()).as("얇은 침낭 방송").isTrue();
        JsonNode noneMatches = search("방수되는 침낭");
        assertThat(noneMatches.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(noneMatches.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-66 백팩을 찾는 손님에게 토트백 방송을 맞는 방송이라고 틀지 않는다")
    void playsOnlyNarrowMatch() {
        Product tote = named(fixtures.searchable("가방", null, 1_000, 1), "가죽 토트백");
        fixtures.liveBroadcast(Instant.now(), tote);

        JsonNode none = search("백팩");
        assertThat(none.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(none.path("live").isNull()).isTrue();
        assertThat(ids(none)).contains(tote.id());
        assertThat(none.at("/products/0/reason").asText()).isEqualTo("찾는 것과 비슷한 가방이에요.");

        Product backpack = named(fixtures.searchable("가방", null, 1_000, 1), "등산 배 낭");
        Broadcast live = fixtures.liveBroadcast(Instant.now().minusSeconds(60), backpack);
        JsonNode found = search("백팩");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(ids(found)).containsExactly(backpack.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("백팩이에요.");
        assertThat(ids(search("가방"))).contains(tote.id(), backpack.id());
    }

    @Test
    @DisplayName("T-66 한 글자 말은 상품 이름의 낱말과 똑같을 때만 맞다")
    void oneLetterNarrowWord() {
        Product apple = named(fixtures.searchable("과일", null, 1_000, 1), "무료배송 사과");
        fixtures.liveBroadcast(Instant.now(), apple);

        assertThat(search("배").path("match").asText()).isEqualTo("SIMILAR");
        Product pear = named(fixtures.searchable("과일", null, 1_000, 1), "나주 배 5kg");
        assertThat(ids(search("배"))).containsExactly(pear.id());
    }

    @ParameterizedTest(name = "{0}은 {1}")
    @DisplayName("T-281-1 기업이 적은 색 이름을 손님이 찾는 색으로 읽는다")
    @CsvSource({
        "차콜, 회색",
        "크림, 베이지색",
        "네이비/화이트, 남색 흰색",
        "스카이 블루, 파란색",
        "다크네이비, 남색",
        "딥그린, 초록색",
        "오트밀, 베이지색",
        "진청, 파란색",
        "민트, 초록색",
        "오로라, ''",
        "밝은색, ''",
        "붉은, ''"
    })
    void readsColorNames(String written, String colors) {
        assertThat(String.join(" ", vocabulary.colorsIn(List.of(written)))).isEqualTo(colors);
    }

    @Test
    @DisplayName("T-281-1 저장할 때와 찾을 때 색 이름을 똑같이 읽는다")
    void readsColorNamesTheSameWhenSearching() {
        List<String> names =
                jdbc.sql(
                                """
                                SELECT DISTINCT front || name FROM search_words
                                CROSS JOIN LATERAL (VALUES (word), (regexp_replace(word, '색$', ''))) AS written (name)
                                CROSS JOIN (VALUES (''), ('다크')) AS fronts (front)
                                WHERE meaning = 'COLOR'
                                """)
                        .query(String.class)
                        .list();
        for (String color : vocabulary.choices().colors()) {
            ColorWords read = vocabulary.colorWords(List.of(color));
            List<String> found =
                    jdbc.sql(
                                    """
                                    SELECT name FROM unnest(:names::text[]) AS name
                                    WHERE name LIKE ANY (:words::text[]) AND NOT name LIKE ANY (:others::text[])
                                    """)
                            .param("names", names.toArray(String[]::new))
                            .param("words", read.words().toArray(String[]::new))
                            .param("others", read.others().toArray(String[]::new))
                            .query(String.class)
                            .list();
            assertThat(found)
                    .as(color)
                    .containsExactlyInAnyOrderElementsOf(
                            names.stream()
                                    .filter(name ->
                                            vocabulary.colorsIn(List.of(name)).contains(color))
                                    .toList());
        }
    }

    @Test
    @DisplayName("T-281-3 여러 색으로 파는 상품은 그 가운데 어느 색으로 찾아도 나오고, 한 색을 빼 달라고 해도 남는다")
    void findsAnyColorOfProduct() {
        Product both = fixtures.searchable("캣타워", null, 1_000, 1);
        jdbc.sql("UPDATE products SET colors = ARRAY['검은색', '빨간색'] WHERE id = :id")
                .param("id", both.id())
                .update();
        Product red = fixtures.searchable("캣타워", "빨간색", 1_000, 1);
        Product unknown = fixtures.searchable("캣타워", null, 1_000, 1);

        assertThat(ids(search("검은색 캣타워"))).containsExactly(both.id());
        assertThat(ids(search("빨간색 캣타워"))).containsExactly(red.id(), both.id());
        assertThat(ids(search("빨간색 말고 캣타워"))).containsExactly(unknown.id(), both.id());
        assertThat(search("검은색 캣타워").at("/products/0/reason").asText()).isEqualTo("검은색 캣타워예요.");
    }

    @Test
    @DisplayName("T-66 색이나 가격이 맞는 것이 없으면 같은 종류를 비슷한 것으로 주고, 방송은 틀지 않는다")
    void relaxesToSameKind() {
        Product bicycle = fixtures.searchable("자전거", "흰색", 300_000, 1);
        fixtures.liveBroadcast(Instant.now(), bicycle);

        JsonNode found = search("검은색 자전거 10만원 이하");

        assertThat(found.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(found.path("live").isNull()).isTrue();
        assertThat(ids(found)).containsExactly(bicycle.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("찾는 것과 비슷한 자전거예요.");
    }

    @Test
    @DisplayName("T-86 노트북 가방을 찾는 손님에게 노트북용이 아닌 가방 방송을 맞는 방송이라고 틀지 않는다")
    void playsOnlyWhenFrontWordMatches() {
        Product plain = fixtures.searchable("캐리어", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), plain);

        JsonNode similar = search("카메라 캐리어");
        assertThat(similar.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(similar.path("live").isNull()).isTrue();
        assertThat(ids(similar)).contains(plain.id());

        Product named = fixtures.searchable("캐리어", null, 1_000, 1);
        jdbc.sql("UPDATE products SET name = '튼튼한 카메라캐리어' WHERE id = :id")
                .param("id", named.id())
                .update();
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now().minusSeconds(900), named);
        for (String sentence : List.of("카메라 캐리어", "디지털카메라용 캐리어")) {
            JsonNode exact = search(sentence);
            assertThat(exact.path("match").asText()).as(sentence).isEqualTo("EXACT");
            assertThat(exact.at("/live/broadcastId").asLong())
                    .as(sentence)
                    .isEqualTo(broadcast.getId());
            assertThat(ids(exact).getFirst()).as(sentence).isEqualTo(named.id());
        }
        assertThat(search("카메라 캐리어").at("/products/0/reason").asText()).contains("'카메라'도 맞아요.");
        assertThat(search("카메라 캐리어").at("/products/1/reason").asText()).doesNotContain("카메라");
        assertThat(search("캐리어").at("/live/product/id").asLong()).isEqualTo(plain.id());
    }

    @Test
    @DisplayName("T-86 앞말이 태그에 다른 말과 붙어 있어도 맞고, 넓은 말을 덧붙이면 앞의 종류만 맞다")
    void findsFrontWordInTagsAndIgnoresWiderWord() {
        Product plain = fixtures.searchable("파우치", null, 1_000, 1);
        Broadcast broadcast = fixtures.liveBroadcast(Instant.now(), plain);
        JsonNode similar = search("태블릿 파우치");
        assertThat(similar.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(similar.at("/products/0/broadcastId").asLong()).isEqualTo(broadcast.getId());

        Product tagged = fixtures.searchable("파우치", null, 1_000, 1, "태블릿수납");
        fixtures.liveBroadcast(Instant.now().minusSeconds(900), tagged);
        assertThat(search("태블릿 파우치").at("/live/product/id").asLong()).isEqualTo(tagged.id());

        Product shoes = fixtures.searchable("장화", null, 1_000, 1);
        Product sandals = fixtures.searchable("샌들", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), sandals);
        JsonNode found = search("장화 신발");
        assertThat(ids(found)).contains(shoes.id()).doesNotContain(sandals.id());
        assertThat(found.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-86 노트북 가방이 있어도 방송하지 않으면, 노트북용이 아닌 가방 방송은 비슷한 것으로만 준다")
    void keepsOtherProductsSimilar() {
        Product named = named(fixtures.searchable("우산", null, 1_000, 1), "헤드폰 우산");
        Product plain = fixtures.searchable("우산", null, 1_000, 1, "방수");
        fixtures.liveBroadcast(Instant.now(), plain);

        JsonNode found = search("헤드폰 우산");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.path("live").isNull()).isTrue();
        assertThat(ids(found)).startsWith(named.id(), plain.id());
        assertThat(found.at("/products/0/similar").asBoolean()).isFalse();
        assertThat(found.at("/products/1/similar").asBoolean()).isTrue();
        assertThat(found.at("/products/1/reason").asText()).startsWith("찾는 것과 비슷한");

        JsonNode both = search("방수 헤드폰 우산");
        assertThat(both.path("match").asText()).as("둘 다 맞는 상품은 없다").isEqualTo("SIMILAR");
        assertThat(both.at("/products/0/similar").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("T-86 앞말이 다른 말의 일부로 든 상품은 맞다고 하지 않는다")
    void ignoresFrontWordInsideAnother() {
        Product other = named(fixtures.searchable("잠옷", null, 1_000, 1), "스트라이프 티셔츠 잠옷");
        fixtures.liveBroadcast(Instant.now(), other);

        JsonNode found = search("셔츠 잠옷");
        assertThat(ids(found)).contains(other.id());
        assertThat(found.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(found.path("live").isNull()).isTrue();
        assertThat(found.path("products").toString()).doesNotContain("'셔츠'도");

        named(other, "티셔츠 말고 셔츠 잠옷");
        assertThat(search("셔츠 잠옷").at("/live/product/id").asLong()).isEqualTo(other.id());
    }

    @Test
    @DisplayName("T-86 앞말은 이름의 낱말에서 시작하거나 한 낱말 안에 있어야 한다")
    void ignoresFrontWordAcrossNameWords() {
        Product product = fixtures.searchable("앞치마", null, 1_000, 1);
        named(product, "미니 트위드 앞치마 3pcs");
        assertThat(search("니트 앞치마").path("match").asText()).isEqualTo("SIMILAR");
        assertThat(search("컴퓨터 앞치마").path("match").asText()).isEqualTo("SIMILAR");
        for (String name : List.of("폭신한니트앞치마", "니트 앞치마", "겨울 니트앞치마")) {
            named(product, name);
            assertThat(search("니트 앞치마").path("match").asText()).as(name).isEqualTo("EXACT");
        }
        named(product, "사무실 PC 앞치마");
        assertThat(search("컴퓨터 앞치마").path("match").asText()).isEqualTo("EXACT");
    }

    @Test
    @DisplayName("T-86 앞말이 둘이면 하나라도 맞는 상품이 앞에 온다")
    void putsPartlyMatchedFirst() {
        Product knit = named(fixtures.searchable("옷걸이", null, 1_000, 1), "니트 전용");
        fixtures.liveBroadcast(Instant.now(), fixtures.searchable("옷걸이", null, 1_000, 1));

        JsonNode found = search("니트 청바지 옷걸이");
        assertThat(ids(found).getFirst()).isEqualTo(knit.id());
        assertThat(found.path("match").asText()).isEqualTo("SIMILAR");
    }

    @Test
    @DisplayName("T-67 똑같이 맞으면 최근 5분에 채팅이 많은 방송을 튼다")
    void picksBusyBroadcast() {
        Broadcast busy =
                fixtures.liveBroadcast(
                        Instant.now().minusSeconds(900),
                        fixtures.searchable("골프채", null, 1_000, 1));
        Broadcast onceBusy =
                fixtures.liveBroadcast(
                        Instant.now().minusSeconds(900),
                        fixtures.searchable("골프채", null, 1_000, 1));
        Broadcast quiet =
                fixtures.liveBroadcast(Instant.now(), fixtures.searchable("골프채", null, 1_000, 1));
        assertThat(search("골프채").at("/live/broadcastId").asLong()).isEqualTo(quiet.getId());

        chat(busy, Instant.now());
        chat(onceBusy, Instant.now().minusSeconds(400));
        chat(onceBusy, Instant.now().minusSeconds(400));

        assertThat(search("골프채").at("/live/broadcastId").asLong()).isEqualTo(busy.getId());
    }

    @Test
    @DisplayName("T-65 종류를 꾸미는 말만 모르면 빼고 찾아 방송을 틀고, 무엇을 뺐는지 알린다. 그 종류의 상품 이름에 있는 말이면 찾는다")
    void unknownWords() {
        Product product = fixtures.searchable("낚싯대", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), product);
        named(fixtures.searchable("등산화", null, 1_000, 1), "뿡뿡이 등산화");

        JsonNode unknown = search("뿡뿡이 낚싯대");
        assertThat(unknown.path("match").asText()).isEqualTo("EXACT");
        assertThat(unknown.at("/live/product/id").asLong()).isEqualTo(product.id());
        assertThat(unknown.path("ignored").asText()).isEqualTo("'뿡뿡이'는 알아듣지 못해서 낚싯대로 찾았어요.");

        named(product, "뿡뿡이 릴");
        JsonNode known = search("뿡뿡이 낚싯대");
        assertThat(known.path("match").asText()).isEqualTo("EXACT");
        assertThat(known.path("ignored").isNull()).isTrue();
        assertThat(known.at("/live/product/id").asLong()).isEqualTo(product.id());
        assertThat(known.at("/products/0/reason").asText()).contains("'뿡뿡이'도 맞아요.");
    }

    @Test
    @DisplayName("T-65 찾는 것 자체나 빼 달라는 말, 없는 크기를 모르면 비슷한 것이라고 하고 방송을 틀지 않는다")
    void unknownTarget() {
        fixtures.liveBroadcast(Instant.now(), fixtures.searchable("드라이기", null, 1_000, 1));
        // 종류를 고르지 않은 다른 상품에 있는 말은 드라이기에 쓰는 말이 아니다.
        named(fixtures.searchable(null, null, 1_000, 1), "270 뽕짝 모음집");

        for (String sentence :
                List.of(
                        "드라이기 뽕짝",
                        "드라이기 뽕짝 추천",
                        "뽕짝 같은 거 말고 드라이기",
                        "뽕짝 없는 드라이기",
                        "XXL 드라이기",
                        "270 드라이기")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
            assertThat(found.path("ignored").isNull()).as(sentence).isTrue();
        }
    }

    @Test
    @DisplayName("T-129 태그를 달지 않았어도 이름에 적혀 있으면 단 것처럼 맞고 방송을 튼다")
    void findsTagInName() {
        Product other = fixtures.searchable("선풍기", null, 1_000, 1);
        Product named = named(fixtures.searchable("선풍기", null, 1_000, 1), "포터블 선풍기 5단");
        Product tagged = fixtures.searchable("선풍기", null, 1_000, 1, "휴대용");
        Product latest = fixtures.searchable("선풍기", null, 1_000, 1);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), named);

        JsonNode found = search("휴대용 선풍기");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(found.at("/live/product/id").asLong()).isEqualTo(named.id());
        assertThat(ids(found)).containsExactly(named.id(), tagged.id(), latest.id(), other.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("선풍기예요. 이름에 '포터블'이 있어요.");
        assertThat(found.at("/products/1/reason").asText()).isEqualTo("휴대용 선풍기예요.");
        named(named, "휴대 포터블 선풍기");
        assertThat(search("휴대용 선풍기").at("/products/0/reason").asText())
                .isEqualTo("선풍기예요. 이름에 '포터블'이 있어요.");
        named(tagged, "휴대용 선풍기");
        assertThat(search("휴대용 선풍기").at("/products/1/reason").asText()).isEqualTo("휴대용 선풍기예요.");
        assertThat(ids(search("휴대용 말고 선풍기"))).containsExactly(latest.id(), other.id());
    }

    @Test
    @DisplayName("T-276-2 기업이 적은 태그와 손님의 말이 달라도 뜻이 같으면 맞다")
    void findsTagsWithSameMeaning() {
        Product plain = fixtures.searchable("옷장", null, 1_000, 1);
        Product written = fixtures.searchable("옷장", null, 1_000, 1, "소가죽");
        Product before = fixtures.searchable("옷장", null, 1_000, 1, "가죽");
        Broadcast live = fixtures.liveBroadcast(Instant.now(), written);

        JsonNode found = search("레더 옷장");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(ids(found)).containsExactly(written.id(), before.id(), plain.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("가죽 옷장이에요.");
        assertThat(ids(search("가죽 말고 옷장"))).containsExactly(plain.id());
        assertThat(ids(search("소가죽"))).contains(written.id(), before.id());
    }

    @Test
    @DisplayName("T-276-2 버리는 말이거나 잘라 읽히는 말도 기업이 단 태그이면 그 말만으로 찾는다")
    void findsByWrittenTag() {
        Product porch = fixtures.searchable("돗자리", null, 1_000, 1, "베란다");
        Product clear = fixtures.searchable("돗자리", null, 1_000, 1, "반투명");

        // '베란다'는 찾는 데 쓰지 않는 말이고, '반투명'은 모르는 '반'과 색 '투명'으로 잘린다.
        assertThat(ids(search("베란다"))).containsExactly(porch.id());
        assertThat(ids(search("베란다 추천해줘"))).containsExactly(porch.id());
        assertThat(ids(search("반투명"))).containsExactly(clear.id());
        assertThat(search("반투명").path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(search("반투명 돗자리"))).as("투명한 돗자리가 아니다").containsExactly(clear.id());

        assertThat(search("베란다 말고").path("match").asText()).isEqualTo("NONE");
        assertThat(search("반투명 보온통").path("match").asText()).isEqualTo("NONE");
        // 이름에 흔한 말이라 태그로 단 것만 본다.
        named(clear, "오늘 저녁 돗자리");
        assertThat(search("오늘").path("match").asText()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("T-276-2 이름에서는 믿지 않는 말도 기업이 태그로 달았으면 믿는다")
    void trustsEveryWordOnTags() {
        fixtures.searchable("부츠", null, 1_000, 1, "엄마");
        assertThat(search("효도 부츠").path("match").asText()).isEqualTo("EXACT");
    }

    @Test
    @DisplayName("T-276-2 앞말 앞에 '무'가 붙은 태그나 이름은 그 앞말이 아니다")
    void ignoresFrontWordInNegatedTag() {
        Product tagged = fixtures.searchable("과자", null, 1_000, 1, "무설탕");
        Product named = named(fixtures.searchable("과자", null, 1_000, 1), "무설탕 과자");
        fixtures.liveBroadcast(Instant.now(), tagged);

        JsonNode none = search("설탕 과자");
        assertThat(none.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(none.path("live").isNull()).isTrue();
        assertThat(ids(none)).contains(tagged.id(), named.id());

        Product sugar = fixtures.searchable("과자", null, 1_000, 1, "설탕듬뿍");
        assertThat(ids(search("설탕 과자"))).startsWith(sugar.id());
    }

    @Test
    @DisplayName("T-276-2 '나무'처럼 '무'로 끝나는 말이 앞말 앞에 있으면 그 앞말로 본다")
    void keepsFrontWordAfterWordEndingInMu() {
        for (String name : List.of("나무 식탁 의자", "원목나무식탁의자")) {
            Product chair = named(fixtures.searchable("의자", null, 1_000, 1), name);
            JsonNode found = search("식탁 의자");
            assertThat(found.path("match").asText()).as(name).isEqualTo("EXACT");
            assertThat(ids(found)).as(name).startsWith(chair.id());
        }
        named(fixtures.searchable("과자", null, 1_000, 1), "바삭한 쿠키(무설탕)");
        assertThat(search("설탕 과자").path("match").asText()).isEqualTo("SIMILAR");
    }

    @Test
    @DisplayName("T-276-2 사전에서 뜻을 떼면 그 말을 단 상품은 더 나오지 않는다")
    void forgetsMeaningOfDisabledWord() {
        fixtures.searchable("러그", null, 1_000, 1, "포근한");
        assertThat(search("따뜻한 러그").path("match").asText()).isEqualTo("EXACT");
        enable("포근한", false);
        try {
            assertThat(search("따뜻한 러그").path("match").asText()).isEqualTo("SIMILAR");
        } finally {
            enable("포근한", true);
        }
    }

    @Test
    @DisplayName("T-129 이름에 있어도 낱말이 다르거나 소재이면 맞다고 하지 않는다")
    void doesNotTrustEveryNameWord() {
        Product stand = named(fixtures.searchable("스피커", null, 1_000, 1), "휴대용품 스피커");
        fixtures.liveBroadcast(Instant.now(), stand);
        assertThat(search("휴대용 스피커").path("match").asText()).isEqualTo("SIMILAR");
        assertThat(search("휴대용 스피커").path("live").isNull()).isTrue();

        Product fake = named(fixtures.searchable("벨트", null, 1_000, 1), "인조 가죽 벨트");
        fixtures.liveBroadcast(Instant.now(), fake);
        JsonNode leather = search("가죽 벨트");
        assertThat(leather.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(leather.path("live").isNull()).isTrue();

        Product eye = named(fixtures.searchable("세럼", null, 1_000, 1), "레티놀 아이 세럼");
        fixtures.liveBroadcast(Instant.now(), eye);
        JsonNode baby = search("아기 세럼");
        assertThat(baby.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(baby.path("live").isNull()).isTrue();

        named(fixtures.searchable("만두", null, 1_000, 1), "할머니 손맛 만두");
        assertThat(search("효도 만두").path("match").asText()).isEqualTo("SIMILAR");

        Product real = fixtures.searchable("벨트", null, 1_000, 1, "가죽");
        assertThat(search("가죽 벨트").path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(search("가죽 벨트")).getFirst()).isEqualTo(real.id());
        Product kids = named(fixtures.searchable("세럼", null, 1_000, 1), "유아 세럼");
        assertThat(search("아기 세럼").path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(search("아기 세럼")).getFirst()).isEqualTo(kids.id());
    }

    @Test
    @DisplayName("T-129 분야가 있는 태그는 그 분야의 종류를 찾을 때만 뜻이 같은 말까지 믿는다")
    void trustsOtherWordsOnlyInTheirDomain() {
        named(fixtures.searchable("바디로션", null, 1_000, 1), "건조한 피부 로션");
        assertThat(search("촉촉한 바디로션").at("/products/0/reason").asText())
                .isEqualTo("바디로션이에요. 이름에 '건조한'이 있어요.");

        Product dried = named(fixtures.searchable("과자", null, 1_000, 1), "건조한 딸기 과자");
        fixtures.liveBroadcast(Instant.now(), dried);
        JsonNode moist = search("촉촉한 과자");
        assertThat(moist.path("ignored").asText()).as("과자에서는 모르는 말").contains("'촉촉한'");
        assertThat(moist.at("/products/0/reason").asText()).isEqualTo("과자예요.");

        // 비누는 뷰티의 종류지만 반려동물의 말은 종류를 가리지 않는다.
        named(fixtures.searchable("비누", null, 1_000, 1), "강아지 비누");
        assertThat(search("반려견 비누").at("/products/0/reason").asText())
                .isEqualTo("비누예요. 이름에 '강아지'가 있어요.");
    }

    @Test
    @DisplayName("T-296-1 기업과 손님이 다른 말을 써도 사전에서 이어 두었으면 맞다")
    void findsByLinkedTag() {
        fixtures.searchable("망원경", null, 1_000, 1);
        Product easy = fixtures.searchable("망원경", null, 1_000, 1, "처음하는", "졸업선물");
        Broadcast live = fixtures.liveBroadcast(Instant.now(), easy);

        for (String sentence : List.of("입문용 망원경", "졸업 망원경", "선물하기 좋은 망원경")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("EXACT");
            assertThat(ids(found).getFirst()).as(sentence).isEqualTo(easy.id());
            assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        }
        assertThat(search("입문용 망원경").at("/products/0/reason").asText()).isEqualTo("초보자용 망원경이에요.");
    }

    @Test
    @DisplayName("T-296-1 넓은 말은 좁은 말을 단 상품도 찾고, 좁은 말은 좁은 상품만 맞다")
    void narrowWordDoesNotFindWider() {
        Product tartan = fixtures.searchable("식탁보", null, 1_000, 1, "타탄체크");
        Product gingham = fixtures.searchable("식탁보", null, 1_000, 1, "깅엄체크");

        JsonNode wide = search("체크무늬 식탁보");
        assertThat(ids(wide)).containsExactlyInAnyOrder(tartan.id(), gingham.id());
        assertThat(wide.at("/products/1/similar").asBoolean()).isFalse();

        JsonNode narrow = search("깅엄체크 식탁보");
        assertThat(ids(narrow)).containsExactly(gingham.id(), tartan.id());
        assertThat(narrow.at("/products/0/reason").asText()).isEqualTo("깅엄체크 식탁보예요.");
        assertThat(narrow.at("/products/1/similar").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("T-296-1 종류의 일부로 읽는 말도 그 태그를 단 상품이면 맞다")
    void findsNarrowKindByTag() {
        fixtures.searchable("다리미", null, 1_000, 1);
        Product steam = fixtures.searchable("다리미", null, 1_000, 1, "스팀");

        JsonNode found = search("스팀 다리미");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found).getFirst()).isEqualTo(steam.id());
    }

    @Test
    @DisplayName("T-296-5 사전에 없는 말도 기업이 그 종류의 상품에 달았으면 적은 그대로 찾는다")
    void findsUnknownTagAsWritten() {
        Product tagged = fixtures.searchable("주전자", null, 1_000, 1, "법랑주전자");
        Product named = named(fixtures.searchable("주전자", null, 1_000, 1), "법랑 꽃무늬 주전자");
        Product other = fixtures.searchable("주전자", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), other);

        for (String sentence : List.of("법랑주전자", "법랑 주전자", "법랑주전자 추천해줘")) {
            JsonNode found = search(sentence);
            assertThat(ids(found)).as(sentence).containsExactly(named.id(), tagged.id());
            assertThat(found.path("ignored").isNull()).as(sentence).isTrue();
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
        // 다른 종류에만 달린 말이면 모르는 말이다.
        assertThat(search("법랑주전자 의자").path("ignored").asText()).contains("'법랑'");
    }

    @Test
    @DisplayName("T-296-5 한 기업이 '분청주전자'라고 달아도 '분청'만 단 상품과 그 방송이 그대로 나온다")
    void keepsTagWrittenWithoutKind() {
        Product before = fixtures.searchable("주전자", null, 1_000, 1, "분청");
        fixtures.liveBroadcast(Instant.now(), before);
        assertThat(ids(search("분청 주전자"))).containsExactly(before.id());

        Product after = fixtures.searchable("주전자", null, 1_000, 1, "분청주전자");
        Product inName = named(fixtures.searchable("주전자", null, 1_000, 1), "분청 찻주전자");

        for (String sentence : List.of("분청 주전자", "분청주전자")) {
            JsonNode found = search(sentence);
            assertThat(ids(found))
                    .as(sentence)
                    .containsExactlyInAnyOrder(before.id(), after.id(), inName.id());
            assertThat(found.at("/live/product/id").asLong()).as(sentence).isEqualTo(before.id());
        }
    }

    @Test
    @DisplayName("T-296-2 뜻이 둘인 말을 태그로 단 상품은 두 뜻으로 다 나온다")
    void findsByEveryMeaningOfTag() {
        Product calendar = fixtures.searchable("달력", null, 1_000, 1, "졸업선물");

        for (String sentence : List.of("졸업 달력", "선물용 달력")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("EXACT");
            assertThat(ids(found)).as(sentence).contains(calendar.id());
        }
    }

    @Test
    @DisplayName("T-296-2 화장품과 먹거리의 말이라도 다른 분야에서 따지는 말이면 알아듣는다")
    void knowsWordsAcrossDomains() {
        Product diaper = fixtures.searchable("기저귀", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), diaper);

        for (String sentence : List.of("유기농 기저귀", "저자극 기저귀", "친환경 기저귀", "향 없는 기저귀")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
        Product organic = fixtures.searchable("기저귀", null, 1_000, 1, "유기농");
        assertThat(ids(search("유기농 기저귀"))).startsWith(organic.id());
    }

    @Test
    @DisplayName("T-296-2 종류를 말하지 않으면 분야가 있는 말은 적은 그대로 먼저 찾는다")
    void readsWordAsWrittenWithoutKind() {
        Product mat = named(fixtures.searchable("욕실매트", null, 1_000, 1), "물결무늬 현관 매트");
        Product powder = fixtures.searchable("파운데이션", null, 1_000, 1, "매트립");

        for (String sentence : List.of("매트", "현관 매트")) {
            assertThat(ids(search(sentence)))
                    .as(sentence)
                    .contains(mat.id())
                    .doesNotContain(powder.id());
        }
        // 그런 상품이 없으면 그 분야의 뜻으로 찾는다.
        assertThat(ids(search("보송보송"))).contains(powder.id());
    }

    @Test
    @DisplayName("T-296-4 '마이크 달린'은 이름에 '마이크'만 적은 상품도 맞다")
    void findsAttachedPartInName() {
        Product mic = named(fixtures.searchable("웹캠", null, 1_000, 1), "풀HD 웹캠 마이크 내장");
        fixtures.liveBroadcast(Instant.now(), mic);
        fixtures.searchable("웹캠", null, 1_000, 1);

        JsonNode found = search("마이크 달린 웹캠");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found).getFirst()).isEqualTo(mic.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("웹캠이에요. 이름에 '마이크'가 있어요.");
        assertThat(found.at("/live/product/id").asLong()).isEqualTo(mic.id());
    }

    @Test
    @DisplayName("T-296-4 태그의 말을 이름에 띄어 적은 상품도 찾는다")
    void findsTagSpacedInName() {
        Product spaced = named(fixtures.searchable("화장대", null, 1_000, 1), "하늘빛 높이 조절 원목 화장대");
        fixtures.searchable("화장대", null, 1_000, 1);

        JsonNode found = search("높낮이조절 화장대");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found).getFirst()).isEqualTo(spaced.id());
    }

    @Test
    @DisplayName("T-296-2 같은 말도 찾는 종류의 분야에 맞는 뜻으로만 읽는다")
    void readsTagInDomainOfKind() {
        fixtures.searchable("하이패스", null, 1_000, 1, "입문용");
        Product driver = fixtures.searchable("하이패스", null, 1_000, 1, "초보운전자");
        fixtures.liveBroadcast(Instant.now(), driver);

        JsonNode found = search("초보 하이패스");
        assertThat(ids(found).getFirst()).isEqualTo(driver.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("초보운전 하이패스예요.");
        assertThat(found.at("/products/1/similar").asBoolean()).as("악기에서만 같은 뜻").isTrue();

        JsonNode unknown = search("숙면 하이패스");
        assertThat(unknown.path("ignored").asText()).as("건강에서만 쓰는 말").contains("'숙면'");
        assertThat(unknown.path("live").isNull()).isFalse();

        // 다른 분야의 말이어도 기업이 이 종류의 상품에 달았으면 그것을 찾는다. 운영자가 한 분야의 뜻만 껐어도 같다.
        jdbc.sql(
                        """
                        INSERT INTO search_words (word, meaning, value, domain, enabled)
                        VALUES ('숙면', 'TAG', '숙면', '뷰티', FALSE)
                        """)
                .update();
        Product sleepy = fixtures.searchable("하이패스", null, 1_000, 1, "숙면");
        assertThat(ids(search("숙면 하이패스"))).containsExactly(sleepy.id());
    }

    @Test
    @DisplayName("T-296-2 다른 분야에서만 같은 뜻인 말을 태그로 단 상품은 맞는 것이 아니다")
    void readsProductTagsInDomainOfKind() {
        Product button = fixtures.searchable("캠핑테이블", null, 1_000, 1, "버튼식");
        fixtures.liveBroadcast(Instant.now(), button);

        JsonNode found = search("원터치 캠핑테이블");
        assertThat(found.path("match").asText()).as("가전에서만 같은 뜻").isEqualTo("SIMILAR");
        assertThat(found.path("live").isNull()).isTrue();

        assertThat(search("버튼식 캠핑테이블").at("/live/product/id").asLong()).isEqualTo(button.id());
    }

    @Test
    @DisplayName("T-213-7 이름이 비슷한 다른 물건은 다른 종류로 찾는다")
    void separatesAlikeKinds() {
        Product watch = fixtures.searchable("시계", null, 1_000, 1);
        Product clock = named(fixtures.searchable("인테리어시계", null, 1_000, 1), "무소음 탁상시계");
        Product washing = fixtures.searchable("세탁세제", null, 1_000, 1);
        Product dogShampoo = named(fixtures.searchable("반려동물샴푸", null, 1_000, 1), "강아지 샴푸");

        assertThat(ids(search("탁상시계"))).contains(clock.id()).doesNotContain(watch.id());
        assertThat(ids(search("손목시계"))).contains(watch.id()).doesNotContain(clock.id());
        assertThat(ids(search("욕실 세제"))).doesNotContain(washing.id());
        assertThat(search("반려견 샴푸").at("/products/0/id").asLong()).isEqualTo(dogShampoo.id());

        // DetailSearchTest가 시계를 모두 세므로, 시험이 도는 순서가 바뀌어도 섞이지 않게 치운다.
        jdbc.sql("DELETE FROM product_options WHERE product_id = :id")
                .param("id", watch.id())
                .update();
        jdbc.sql("DELETE FROM products WHERE id = :id").param("id", watch.id()).update();
    }

    @Test
    @DisplayName("T-213-7 새 종류의 이름을 띄어 쓴 상품이 다른 종류에 있어도 비슷한 것으로 보여 준다")
    void findsSpacedNameInOtherKind() {
        Product litterBox = named(fixtures.searchable("고양이모래", null, 1_000, 1), "후드형 고양이 화장실");

        JsonNode found = search("고양이 화장실");

        assertThat(ids(found)).containsExactly(litterBox.id());
        assertThat(found.path("match").asText()).isEqualTo("SIMILAR");
    }

    @Test
    @DisplayName("T-213-7 쓰임새로 풀어 쓰면 '옷'만 알아듣고 다른 옷 방송을 틀지 않는다")
    void findsDescribedKind() {
        Product pajamas = fixtures.searchable("잠옷", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), pajamas);
        // 나중에 시작한 방송이 앞에 오니, '옷'만 알아들으면 후드티가 나온다.
        fixtures.liveBroadcast(Instant.now(), fixtures.searchable("후드티", null, 1_000, 1));

        JsonNode found = search("잠잘 때 입는 옷");

        assertThat(found.at("/live/product/id").asLong()).isEqualTo(pajamas.id());
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
    }

    @Test
    @DisplayName("T-213-7 '왁스'라고만 적은 세차용품도 자동차 왁스다")
    void findsCarWax() {
        Product wax = named(fixtures.searchable("세차용품", null, 1_000, 1), "고광택 왁스");

        assertThat(search("자동차 왁스").at("/products/0/id").asLong()).isEqualTo(wax.id());
        assertThat(search("자동차 왁스").path("match").asText()).isEqualTo("EXACT");
    }

    @Test
    @DisplayName("T-129 사전에서 끈 말은 이름에 있어도 태그로 보지 않는다")
    void doesNotTrustDisabledWordInName() {
        Product bag = fixtures.searchable("침낭", null, 1_000, 1);
        // 태그의 이름을 꺼도, 뜻이 같은 말을 꺼도 그 말만 믿지 않는다.
        for (String off : List.of("캠핑용", "아웃도어")) {
            named(bag, off + " 침낭");
            assertThat(search("캠핑 침낭").path("match").asText()).as(off).isEqualTo("EXACT");
            enable(off, false);
            try {
                assertThat(search("캠핑 침낭").path("match").asText()).as(off).isEqualTo("SIMILAR");
            } finally {
                enable(off, true);
            }
        }
    }

    @Test
    @DisplayName("T-129 찾는 말과 빼는 말이 같은 태그이면 그 태그로는 찾지도 빼지도 않는다")
    void forgetsConflictingTags() {
        Product fall = named(fixtures.searchable("목도리", null, 1_000, 1), "가을 목도리");
        Product tagged = fixtures.searchable("목도리", null, 1_000, 1, "간절기");
        Product winter = fixtures.searchable("목도리", null, 1_000, 1, "겨울용");

        // 앞에 세우지도 않으므로 최근에 올린 것부터 나온다.
        assertThat(ids(search("봄 말고 가을 목도리"))).containsExactly(winter.id(), tagged.id(), fall.id());
        assertThat(ids(search("봄 말고 겨울 목도리"))).containsExactly(winter.id());
    }

    @Test
    @DisplayName("T-129 사전에서 꺼 둔 태그의 이름도 상품 이름에 있으면 맞는다")
    void findsDisabledTagNameInName() {
        Product gift = named(fixtures.searchable("체중계", null, 1_000, 1), "부모님선물 체중계");

        JsonNode found = search("부모님 선물 체중계");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found).getFirst()).isEqualTo(gift.id());
    }

    @Test
    @DisplayName("T-65 사전에서 끈 말은 상품에 달려 있어도 찾지 못한다")
    void disabledWord() {
        fixtures.searchable("라켓", null, 1_000, 1, "쓰레기태그");
        assertThat(search("쓰레기태그").path("match").asText()).isEqualTo("EXACT");

        jdbc.sql(
                        """
                        INSERT INTO search_words (word, meaning, value, enabled)
                        VALUES ('쓰레기태그', 'TAG', '쓰레기태그', FALSE)
                        """)
                .update();

        assertThat(search("쓰레기태그").path("match").asText()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("T-65 찾는 말이 비었거나 100자를 넘으면 400이고, 이상한 글자에도 멈추지 않는다")
    void rejectsWrongSentence() {
        assertThat(ask("").status()).isEqualTo(400);
        assertThat(ask("   ").status()).isEqualTo(400);
        assertThat(ask("가".repeat(101)).errorCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(visitor.get("/api/search").status()).isEqualTo(400);
        for (String text : List.of("'; DROP TABLE products; --", "\u0000패딩", "%", "{}", "🧥🧥")) {
            assertThat(ask(text).status()).as(text).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("T-70 찾은 문장과 처음 고른 방송을 남긴다")
    void logsSearch() {
        Product product = fixtures.searchable("아이스박스", null, 1_000, 1);
        Broadcast live = fixtures.liveBroadcast(Instant.now(), product);
        Broadcast other = fixtures.liveBroadcast(Instant.now());
        String id = search("아이스박스 있나요").path("id").asText();

        assertThat(choose(id, live.getId()).status()).isEqualTo(200);
        assertThat(choose(id, other.getId()).status()).isEqualTo(200);
        assertThat(choose(id, 999_999_999).status()).as("고른 뒤에 온 없는 방송").isEqualTo(404);

        Map<String, Object> saved =
                jdbc.sql(
                                """
                                SELECT sentence, match, product_count, live_broadcast_id, chosen_broadcast_id
                                FROM search_logs WHERE id = :id
                                """)
                        .param("id", UUID.fromString(id))
                        .query()
                        .singleRow();
        assertThat(saved)
                .containsEntry("sentence", "아이스박스 있나요")
                .containsEntry("match", "EXACT")
                .containsEntry("product_count", 1)
                .containsEntry("live_broadcast_id", live.getId())
                .containsEntry("chosen_broadcast_id", live.getId());
        assertThat(choose(UUID.randomUUID().toString(), live.getId()).status()).isEqualTo(404);
        String unused = search("아이스박스").path("id").asText();
        assertThat(choose(unused, 999_999_999).status()).isEqualTo(404);
    }

    private JsonNode search(String sentence) {
        Answer answer = ask(sentence);
        assertThat(answer.status()).as(sentence).isEqualTo(200);
        return answer.data();
    }

    private Answer ask(String sentence) {
        return visitor.get("/api/search?q=" + URLEncoder.encode(sentence, StandardCharsets.UTF_8));
    }

    private Answer choose(String searchId, long broadcastId) {
        return visitor.post(
                "/api/search/" + searchId + "/choice", Map.of("broadcastId", broadcastId));
    }

    private void enable(String word, boolean enabled) {
        jdbc.sql("UPDATE search_words SET enabled = :enabled WHERE word = :word")
                .param("enabled", enabled)
                .param("word", word)
                .update();
    }

    private Product named(Product product, String name) {
        jdbc.sql("UPDATE products SET name = :name WHERE id = :id")
                .param("name", name)
                .param("id", product.id())
                .update();
        return product;
    }

    private static List<Long> ids(JsonNode found) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .map(product -> product.path("id").asLong())
                .toList();
    }

    private void chat(Broadcast broadcast, Instant at) {
        jdbc.sql(
                        """
                        INSERT INTO chat_messages
                            (broadcast_id, member_id, client_id, body, sent_at, offset_ms)
                        VALUES (:broadcast, :member, gen_random_uuid(), '안녕하세요', :at, 0)
                        """)
                .param("broadcast", broadcast.getId())
                .param("member", fixtures.member(Role.BUYER))
                .param("at", Timestamp.from(at))
                .update();
    }
}
