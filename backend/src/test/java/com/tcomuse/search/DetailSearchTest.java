package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 상품 정보의 답과 옵션으로 찾기, 이어서 보기. DB를 다른 시험과 함께 쓰므로 시험마다 다른 종류의 상품을 만든다. */
@IntegrationTest
class DetailSearchTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private SearchVocabulary vocabulary;
    @Autowired private PlatformTransactionManager transactions;

    private Browser visitor;

    @BeforeEach
    void visit() {
        visitor = Browser.visit(port);
    }

    @Test
    @DisplayName("T-277-1 태그를 달지 않았어도 상품 정보에 그렇게 답했으면 맞고 방송을 튼다")
    void findsByAnswer() {
        Product little = answered(product("시계"), "{\"waterproof\": \"생활 방수\"}");
        Product fully = answered(product("시계"), "{\"waterproof\": \"완전 방수\"}");
        Product none = answered(product("시계"), "{\"waterproof\": \"방수 안 돼요\"}");
        Broadcast live = fixtures.liveBroadcast(Instant.now(), little);

        JsonNode found = search("방수 시계");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.at("/live/broadcastId").asLong()).isEqualTo(live.getId());
        assertThat(ids(found)).containsExactly(little.id(), fully.id(), none.id());
        assertThat(found.at("/products/1/reason").asText()).isEqualTo("방수 시계예요.");
        assertThat(similar(found)).containsExactly(false, false, true);
        assertThat(ids(search("방수 말고 시계"))).containsExactly(none.id());
    }

    @Test
    @DisplayName("T-277-1 사전에 없는 말도 상품 정보의 답이면 찾는다")
    void findsWordOnlyInAnswers() {
        Product home = answered(product("김치"), "{\"originType\": \"국산\"}");
        Product imported = answered(product("김치"), "{\"originType\": \"수입산\"}");
        Product named = named(product("김치"), "국내산 김치");

        JsonNode found = search("국산 김치");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found)).containsExactly(named.id(), home.id(), imported.id());
        assertThat(similar(found)).containsExactly(false, false, true);
        assertThat(found.at("/products/1/reason").asText()).isEqualTo("국산 김치예요.");
        assertThat(ids(search("국산 말고 김치"))).containsExactly(imported.id());
    }

    @Test
    @DisplayName("T-277-1 '미국산'을 국산이라고 하거나 국산 방송을 틀지 않는다")
    void neverReadsForeignAsHomegrown() {
        Product home = answered(product("닭고기"), "{\"originType\": \"국산\"}");
        fixtures.liveBroadcast(Instant.now(), home);

        JsonNode none = search("미국산 닭고기");

        assertThat(none.path("live").isNull()).isTrue();
        assertThat(none.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(told(none, List.of(home), "reason")).containsExactly("찾는 것과 비슷한 닭고기예요.");

        Product american = named(product("닭고기"), "미국산 닭고기 1kg");
        assertThat(ids(search("미국산 닭고기"))).containsExactly(american.id());
    }

    @Test
    @DisplayName("T-277-5 '롱'과 '패딩' 사이에 다른 말이 있어도 롱패딩만 준다")
    void readsLengthApartFromKind() {
        Product shorter = named(product("패딩"), "숏패딩");
        Product longer = named(product("패딩"), "롱패딩");
        fixtures.liveBroadcast(Instant.now(), shorter);

        for (String sentence : List.of("롱 뿡뿡이 패딩", "긴 뿡뿡이 패딩", "패딩 롱", "롱 다운재킷")) {
            JsonNode found = search(sentence);
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
            assertThat(told(found, List.of(shorter, longer), "id"))
                    .as(sentence)
                    .containsExactly("" + longer.id());
        }
        fixtures.liveBroadcast(Instant.now(), product("양말"));
        JsonNode socks = search("롱 양말");
        assertThat(socks.path("match").asText()).as("길이를 모르는 종류").isEqualTo("SIMILAR");
        assertThat(socks.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-65 '받침대'처럼 아는 말에 붙어 다른 말이 된 것은 빼고 찾지 않는다")
    void neverIgnoresPartOfWord() {
        fixtures.liveBroadcast(Instant.now(), tagged(product("침대"), "가죽"));

        for (String sentence :
                List.of("뿡뿡이 받침대", "돌침대", "돌 침대", "인조가죽 침대", "인조 가죽 침대", "비건 가죽 침대")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
        for (String sentence : List.of("뿡뿡이침대", "뿡뿡이 침대", "새 침대", "비건 침대")) {
            assertThat(search(sentence).path("live").isNull()).as(sentence).isFalse();
        }
    }

    @Test
    @DisplayName("T-277-2 T-277-3 '말고' 앞의 크기와 무게를 찾는 것으로 읽지 않는다")
    void neverWantsWhatIsRefused() {
        Product sandals = options(product("샌들"), "검정:270:3");
        fixtures.liveBroadcast(Instant.now(), sandals);
        Product nuts = answered(product("견과류"), weight("500", "g", 500));
        fixtures.liveBroadcast(Instant.now(), nuts);

        for (String sentence : List.of("270 말고 샌들", "500g 말고 1kg 견과류")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
        }
    }

    @Test
    @DisplayName("T-277-2 색을 '금'이나 '블랙、화이트'로 적어도 남은 상품을 품절이라고 하지 않는다")
    void neverCallsWrittenColorSoldOut() {
        Product gold = options(product("팔찌"), "금:11호:3");
        Product both = options(product("팔찌"), "블랙、화이트:11호:3");

        assertThat(search("금색 팔찌").at("/products/0/id").asLong()).isEqualTo(gold.id());
        assertThat(search("금색 팔찌").at("/products/0/soldOut").asBoolean()).isFalse();
        assertThat(search("흰색 팔찌").at("/products/0/id").asLong()).isEqualTo(both.id());
        assertThat(search("흰색 팔찌").at("/products/0/soldOut").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("T-277-2 '네이비블루'가 남았다고 다 팔린 파란색을 살 수 있다고 하지 않는다")
    void readsOptionColorAsWhole() {
        Product shirt = options(product("셔츠"), "블루:M:0", "네이비블루:M:3");

        assertThat(search("파란색 M 셔츠").at("/products/0/id").asLong()).isEqualTo(shirt.id());
        assertThat(search("파란색 M 셔츠").at("/products/0/soldOut").asBoolean()).isTrue();
        assertThat(search("남색 M 셔츠").at("/products/0/soldOut").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("T-277-2 '반투명'을 찾는데 투명한 것이 다 팔렸다고 품절이라고 하지 않는다")
    void ignoresColorInsideTag() {
        Product umbrella =
                options(fixtures.searchable("우산", null, 1_000, 1, "반투명"), "투명:M:0", "검정:M:3");

        JsonNode found = search("반투명 우산").at("/products/0");
        assertThat(found.path("id").asLong()).isEqualTo(umbrella.id());
        assertThat(found.path("soldOut").asBoolean()).isFalse();
        assertThat(search("투명 우산").at("/products/0/soldOut").asBoolean()).isTrue();
        remove(umbrella);
    }

    @Test
    @DisplayName("T-277-1 '무농약'이나 '친환경'을 단 상품을 유기농이라고 하지 않는다")
    void neverCallsOthersOrganic() {
        Product organic = fixtures.searchable("채소", null, 1_000, 1, "유기농");
        Product other = fixtures.searchable("채소", null, 1_000, 1, "무농약", "친환경");

        JsonNode found = search("유기농 채소");

        assertThat(ids(found)).containsExactly(organic.id(), other.id());
        assertThat(similar(found)).containsExactly(false, true);
        assertThat(found.at("/products/1/reason").asText()).isEqualTo("찾는 것과 비슷한 채소예요.");
        assertThat(search("무농약 채소").at("/products/0/reason").asText()).isEqualTo("무농약 채소예요.");
    }

    @Test
    @DisplayName("T-277-1 강아지용이라고 답한 반려동물옷은 이름에 없어도 강아지옷이다")
    void readsNarrowKindFromTag() {
        Product dog = answered(product("반려동물옷"), "{\"petKind\": \"강아지\"}");
        Product cat = answered(product("반려동물옷"), "{\"petKind\": \"고양이\"}");
        Product tagged = tagged(product("반려동물옷"), "애견");
        List<Product> mine = List.of(dog, cat, tagged);

        JsonNode found = search("강아지 옷");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(found.path("missing").isNull()).isTrue();
        assertThat(told(found, mine, "id")).containsExactly("" + tagged.id(), "" + dog.id());
        assertThat(told(found, mine, "reason")).containsOnly("강아지옷이에요.");
        assertThat(told(search("고양이 옷"), mine, "id")).containsExactly("" + cat.id());

        Product food = answered(product("사료"), "{\"petKind\": \"강아지\"}");
        assertThat(ids(search("강아지옷 말고 사료"))).as("옷이 아닌 강아지용은 남긴다").contains(food.id());
        assertThat(told(search("강아지옷 말고 반려동물옷"), mine, "id")).containsExactly("" + cat.id());
    }

    @Test
    @DisplayName("T-277-1 어디에 쓸 수 있는지 답한 그릇과 냄비를 '되는'을 붙여 찾는다")
    void findsWhereItWorks() {
        Product works = answered(product("냄비"), "{\"induction\": \"쓸 수 있어요\"}");
        Product fails = answered(product("냄비"), "{\"induction\": \"쓸 수 없어요\"}");
        Product bowl = answered(product("그릇"), "{\"microwave\": \"쓸 수 있어요\"}");
        Product other = answered(product("그릇"), "{\"microwave\": \"쓸 수 없어요\"}");

        JsonNode pots = search("인덕션 되는 냄비");
        JsonNode bowls = search("전자레인지 되는 그릇");

        assertThat(pots.path("ignored").isNull()).isTrue();
        assertThat(ids(pots)).containsExactly(works.id(), fails.id());
        assertThat(similar(pots)).containsExactly(false, true);
        assertThat(pots.at("/products/0/reason").asText()).isEqualTo("냄비예요. '인덕션'도 맞아요.");
        for (String sentence : List.of("인덕션 냄비", "인덕션용 냄비")) {
            assertThat(similar(search(sentence))).as(sentence).containsExactly(false, true);
        }
        assertThat(bowls.path("ignored").isNull()).isTrue();
        assertThat(ids(bowls)).containsExactly(bowl.id(), other.id());
        assertThat(similar(bowls)).containsExactly(false, true);
        for (String sentence : List.of("인덕션", "휴대용 인덕션", "미니 식기세척기")) {
            assertThat(search(sentence).path("match").asText())
                    .as("쓰는 곳이 아니라 그 물건을 찾음: " + sentence)
                    .isNotEqualTo("EXACT");
        }
    }

    @Test
    @DisplayName("T-277-5 그 종류의 상품이 하나도 없으면 이름에 그 말이 있는 다른 종류를 비슷한 것으로 준다")
    void fallsBackToName() {
        Product toy = named(product("장난감"), "토스터 모양 장난감");
        fixtures.liveBroadcast(Instant.now(), toy);

        for (String sentence : List.of("토스터", "뽕짝 토스터", "5천원 이하 빨간 토스터")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(ids(found)).as(sentence).containsExactly(toy.id());
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
            assertThat(found.at("/products/0/reason").asText())
                    .isEqualTo("찾는 것과 비슷한 장난감이에요. '토스터'도 맞아요.");
        }
    }

    @Test
    @DisplayName("T-277-5 롱코트가 없으면 없다고 알리고, 길이를 안 적은 코트 다음에 숏코트를 둔다. 방송은 틀지 않는다")
    void putsOppositeLast() {
        // 코트는 다른 시험도 만들어, 여기서 만든 것끼리의 순서만 본다.
        Product shorter = named(product("코트"), "하프 코트");
        Product answeredShort = answered(product("코트"), "{\"length\": \"짧아요\"}");
        Product plain = product("코트");
        fixtures.liveBroadcast(Instant.now(), shorter);
        List<Product> mine = List.of(shorter, answeredShort, plain);

        JsonNode none = search("롱코트");

        assertThat(none.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(none.path("missing").asText()).isEqualTo("롱코트는 지금 없어요. 다른 코트를 보여드릴게요.");
        assertThat(none.path("live").isNull()).isTrue();
        assertThat(told(none, mine, "id"))
                .containsExactly("" + plain.id(), "" + shorter.id(), "" + answeredShort.id());
        assertThat(told(none, mine, "opposite")).containsExactly("false", "true", "true");
        assertThat(told(none, mine, "reason"))
                .containsExactly("찾는 것과 비슷한 코트예요.", "숏코트예요.", "숏코트예요.");
        assertThat(search("5천원 이하 롱코트").path("missing").asText()).startsWith("딱 맞는 롱코트는 지금 없어요.");
        assertThat(search("5만원대 말고 롱코트").path("missing").asText()).startsWith("딱 맞는 롱코트는 지금 없어요.");

        Product longer = answered(product("코트"), "{\"length\": \"길어요\"}");
        for (String sentence : List.of("롱코트", "긴 코트", "롱 코트")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("EXACT");
            assertThat(ids(found)).as(sentence).containsExactly(longer.id());
            assertThat(found.path("missing").isNull()).as(sentence).isTrue();
            assertThat(found.at("/products/0/reason").asText()).isEqualTo("롱코트예요.");
        }
        assertThat(ids(search("방수 롱코트"))).as("방수가 아니어도 롱코트가 먼저다").containsExactly(longer.id());

        Product apart = named(product("코트"), "싱글 롱 울 코트");
        Product shortApart = named(product("코트"), "숏 울 코트");
        assertThat(ids(search("롱코트")))
                .as("'롱'과 '코트'가 떨어진 이름")
                .containsExactly(apart.id(), longer.id());
        assertThat(ids(search("롱코트 말고 코트"))).contains(shortApart.id()).doesNotContain(apart.id());

        Product longPadding = answered(product("패딩"), "{\"length\": \"길어요\"}");
        assertThat(ids(search("롱패딩 말고 코트")))
                .as("길다고 답한 코트는 롱패딩이 아니다")
                .contains(longer.id())
                .doesNotContain(longPadding.id());

        Product ankle = named(product("부츠"), "가죽 앵클부츠");
        product("부츠");
        assertThat(ids(search("숏 부츠"))).as("앵클부츠의 다른 말").containsExactly(ankle.id());
    }

    @Test
    @DisplayName("T-277-5 두꺼운 것을 찾는데 얇은 것은 다른 말이 맞아도 맨 뒤이고 방송도 틀지 않는다")
    void neverPlaysOppositeTag() {
        Product thin = answered(product("이불"), "{\"thickness\": \"얇아요\"}");
        fixtures.liveBroadcast(Instant.now(), tagged(thin, "방수"));
        Product plain = product("이불");
        Product both = tagged(answered(product("이불"), "{\"thickness\": \"얇아요\"}"), "두꺼운", "방수");

        JsonNode found = search("두꺼운 방수 이불");

        assertThat(ids(found)).containsExactly(both.id(), plain.id(), thin.id());
        assertThat(similar(found)).containsExactly(false, true, true);
        assertThat(told(found, List.of(both, plain, thin), "opposite"))
                .containsExactly("false", "false", "true");
        assertThat(found.path("live").isNull()).isTrue();
        assertThat(found.at("/products/2/reason").asText()).isEqualTo("얇은 방수 이불이에요.");
    }

    @Test
    @DisplayName("T-277-1 방수인 것이 따로 있으면, 방수가 아닌 상품의 방송은 틀지 않고 비슷한 것은 남은 것부터 준다")
    void neverPlaysProductWithoutTag() {
        Product waterproof = tagged(product("수납함"), "방수");
        Product onAir = product("수납함");
        Product inStock = product("수납함");
        Product soldOut = product("수납함");
        jdbc.sql("UPDATE product_options SET stock = 0 WHERE product_id = :id")
                .param("id", soldOut.id())
                .update();
        fixtures.liveBroadcast(Instant.now(), onAir);

        JsonNode found = search("방수 수납함");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found))
                .containsExactly(waterproof.id(), onAir.id(), inStock.id(), soldOut.id());
        assertThat(found.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-277-2 색과 크기를 함께 가진 상품만 찾고, 그 색과 크기가 다 팔렸으면 품절로 뒤에 준다")
    void findsColorAndSizeTogether() {
        Product both = options(product("레깅스"), "검정:M:1", "검정:L:0");
        Product soldOut = options(product("레깅스"), "블랙:M사이즈:0", "블랙:L:5");
        Product apart = options(product("레깅스"), "검정:L:5", "흰색:M:5");
        Product navy = options(product("레깅스"), "다크네이비:M:5");
        Broadcast soldOutLive = fixtures.liveBroadcast(Instant.now(), soldOut);

        JsonNode found = search("검정 M 레깅스");

        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found)).containsExactly(both.id(), soldOut.id());
        assertThat(found.at("/products/0/soldOut").asBoolean()).isFalse();
        assertThat(found.at("/products/1/soldOut").asBoolean()).isTrue();
        assertThat(found.path("live").isNull()).as("그 크기가 품절인 방송").isTrue();
        assertThat(ids(search("미디엄 검정 레깅스"))).containsExactly(both.id(), soldOut.id());
        assertThat(ids(search("L 레깅스"))).containsExactly(soldOut.id(), apart.id(), both.id());
        assertThat(search("L 레깅스").at("/live/broadcastId").asLong()).isEqualTo(soldOutLive.getId());

        JsonNode none = search("흰색 L 레깅스");
        assertThat(none.path("match").asText()).as("그 조합은 없음").isEqualTo("SIMILAR");
        assertThat(ids(none)).contains(navy.id());

        JsonNode dark = search("네이비 M 레깅스");
        assertThat(dark.path("match").asText()).as("색 이름의 끝으로 읽음").isEqualTo("EXACT");
        assertThat(ids(dark).getFirst()).isEqualTo(navy.id());
    }

    @Test
    @DisplayName("T-277-2 신발 크기는 단위를 적지 않아도 찾고, 그 종류에 없는 크기는 모르는 말이다")
    void findsShoeSize() {
        Product small = options(product("슬리퍼"), "검정:260mm:1");
        options(product("슬리퍼"), "검정:265:1");

        assertThat(ids(search("260 슬리퍼"))).containsExactly(small.id());
        assertThat(ids(search("260mm 슬리퍼"))).containsExactly(small.id());
        assertThat(search("999 슬리퍼").path("match").asText()).isEqualTo("SIMILAR");
    }

    @Test
    @DisplayName("T-277-3 무게와 부피는 적은 단위가 달라도 찾고, 정보에 없으면 이름에서 찾는다")
    void findsByAmount() {
        Product half = answered(product("돼지고기"), weight("0.5", "kg", 500));
        Product grams = answered(product("돼지고기"), weight("500", "g", 500));
        Product big = answered(product("돼지고기"), weight("5", "kg", 5000));
        Product named = named(product("돼지고기"), "맛있는 돼지고기 500g");
        Product unknown = product("돼지고기");
        Product twoPacks =
                answered(named(product("돼지고기"), "돼지고기 500g 두 팩"), weight("1", "kg", 1000));

        JsonNode found = search("500g 돼지고기");
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(found)).containsExactly(named.id(), grams.id(), half.id());
        assertThat(found.at("/products/0/reason").asText()).isEqualTo("돼지고기예요. 무게도 맞아요.");
        assertThat(ids(search("0.5kg 돼지고기"))).containsExactly(named.id(), grams.id(), half.id());
        assertThat(ids(search("1kg 돼지고기"))).containsExactly(twoPacks.id());
        assertThat(ids(search("1kg 이하 돼지고기")))
                .containsExactly(twoPacks.id(), grams.id(), half.id());
        assertThat(ids(search("1kg 미만 돼지고기"))).containsExactly(grams.id(), half.id());
        assertThat(ids(search("1kg 이상 돼지고기"))).containsExactly(twoPacks.id(), big.id());
        assertThat(ids(search("1kg 넘는 돼지고기"))).containsExactly(big.id());
        assertThat(ids(search("돼지고기"))).contains(unknown.id());

        Product bottle =
                answered(
                        product("텀블러"),
                        "{\"capacity\": {\"value\": 0.5, \"unit\": \"L\", \"ml\": 500}}");
        Product large =
                answered(
                        product("텀블러"),
                        "{\"capacity\": {\"value\": 1, \"unit\": \"L\", \"ml\": 1000}}");
        assertThat(ids(search("500ml 텀블러"))).containsExactly(bottle.id());
        assertThat(ids(search("1리터 이상 텀블러"))).containsExactly(large.id());
    }

    @Test
    @DisplayName("T-277-4 스무 개씩 이어서 모두 보여 주고, 같은 상품을 두 번 주지 않는다")
    void continuesFromLastProduct() {
        // 방송 중 3개, 살 수 있는 것 25개, 품절 4개, 덜 맞는 것 22개.
        List<Product> live = many(3, "커튼", 1, "두꺼운");
        List<Product> recent = many(25, "커튼", 1, "두꺼운");
        List<Product> soldOut = many(4, "커튼", 0, "두꺼운");
        List<Product> similar = many(22, "커튼", 1);
        live.forEach(each -> fixtures.liveBroadcast(Instant.now(), each));

        List<JsonNode> pages = pages("두꺼운 커튼");

        assertThat(pages)
                .extracting(page -> page.path("products").size())
                .containsExactly(20, 20, 14);
        List<Long> expected = new ArrayList<>();
        for (List<Product> each : List.of(live, recent, soldOut, similar)) {
            expected.addAll(newestFirst(each));
        }
        assertThat(pages.stream().flatMap(page -> ids(page).stream()))
                .containsExactlyElementsOf(expected);
        assertThat(pages.getFirst().path("live").isNull()).isFalse();
        assertThat(pages.get(1).path("live").isNull()).isTrue();
        assertThat(pages.get(2).path("match").asText()).isEqualTo("SIMILAR");
    }

    @Test
    @DisplayName("T-277-4 찾은 상품은 종류를 고르지 않았어도 비슷한 상품보다 앞에 온다")
    void putsFoundBeforeSimilar() {
        Product found = answered(product("화분"), "{\"originType\": \"국산\"}");
        Product kindless = named(fixtures.searchable(null, null, 1_000, 1), "국산 화분");
        Product soldOut = fixtures.searchable("화분", null, 1_000, 0, "국산");
        Product similar = product("화분");

        JsonNode page = search("국산 화분");

        assertThat(ids(page))
                .containsExactly(found.id(), soldOut.id(), kindless.id(), similar.id());
        assertThat(similar(page)).containsExactly(false, false, false, true);
    }

    @Test
    @DisplayName("T-277-4 딱 스무 개면 더 있다고 하지 않고, 보는 사이에 새 상품이 올라와도 밀리지 않는다")
    void keepsPlaceWhenProductsAreAdded() {
        many(20, "거울", 1);
        assertThat(search("거울").path("next").isNull()).isTrue();

        Product oldest = fixtures.searchable("액자", null, 1_000, 1);
        List<Product> rest = many(20, "액자", 1);
        JsonNode first = search("액자");
        assertThat(ids(first)).containsExactlyElementsOf(newestFirst(rest));
        many(3, "액자", 1);

        JsonNode next = more("액자", first.path("next").asText());
        assertThat(ids(next)).containsExactly(oldest.id());
        assertThat(next.path("next").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-277-4 보는 사이에 남은 상품이 사라져도, 앞에서 본 것을 비슷한 것으로 또 주지 않는다")
    void neverChangesWayWhileContinuing() {
        // 색이 다른 것 하나, 색이 맞는 것 21개.
        options(product("스마트워치"), "검정:M:1");
        Product last = options(product("스마트워치"), "보라:M:1");
        for (int i = 0; i < 20; i++) {
            options(product("스마트워치"), "보라:M:1");
        }
        String rest = search("보라색 스마트워치").path("next").asText();
        assertThat(ids(more("보라색 스마트워치", rest))).containsExactly(last.id());
        remove(last);
        assertThat(ids(more("보라색 스마트워치", rest))).isEmpty();

        // 딸기 21개, 다른 과일 하나.
        product("과일");
        Product berry = named(product("과일"), "설향 딸기");
        IntStream.range(0, 20).forEach(i -> named(product("과일"), "금실 딸기"));
        rest = search("딸기").path("next").asText();
        assertThat(ids(more("딸기", rest))).containsExactly(berry.id());
        remove(berry);
        assertThat(ids(more("딸기", rest))).isEmpty();
    }

    @Test
    @DisplayName("T-277-4 색이 맞는 것이 없어 종류만 보고 준 것은, 보는 사이에 그 색이 올라와도 이어서 준다")
    void continuesKindOnly() {
        Product oldest = options(product("프라이팬"), "검정:M:1");
        for (int i = 0; i < 20; i++) {
            options(product("프라이팬"), "검정:M:1");
        }
        JsonNode first = search("보라색 프라이팬");
        assertThat(first.path("match").asText()).isEqualTo("SIMILAR");
        options(product("프라이팬"), "보라:M:0");

        JsonNode next = more("보라색 프라이팬", first.path("next").asText());

        // 새로 올라온 보라색은 색이 맞아 이미 지나온 맨 앞에 놓인다.
        assertThat(ids(next)).containsExactly(oldest.id());
        assertThat(next.path("match").asText()).isEqualTo("SIMILAR");
    }

    @Test
    @DisplayName("T-277-4 이어서 본 것은 검색 기록에 남기지 않고, 없는 자리를 보내면 400이다")
    void doesNotLogNextPages() {
        many(21, "도마", 1);
        JsonNode first = search("도마");
        long before = logs("도마");

        JsonNode next = more("도마", first.path("next").asText());

        assertThat(next.path("id").isNull()).isTrue();
        assertThat(logs("도마")).isEqualTo(before);
        for (String place :
                List.of(
                        "0-0-0-3-0-1",
                        "5-0-0-1-0-1",
                        "1-0-1",
                        "0-0-0-1-0-1; DROP",
                        "0-0-0-1-9999999999999-1",
                        "")) {
            Answer answer = ask("도마", place);
            assertThat(answer.status()).as(place).isEqualTo(400);
            assertThat(answer.errorCode()).as(place).isEqualTo("VALIDATION_ERROR");
        }
    }

    @Test
    @DisplayName("T-277-6 가격, 색, 무게, 부피, 크기로만 찾아도 색인을 쓴다")
    void usesIndexes() {
        assertThat(plan("products p", "p.price <= 500")).contains("ix_products_price");
        assertThat(plan("products p", "p.colors && ARRAY['보라색']::text[]"))
                .contains("ix_products_colors");
        assertThat(plan("products p", ProductSearchQuery.WEIGHT + " <= 10"))
                .contains("ix_products_weight");
        assertThat(plan("products p", ProductSearchQuery.VOLUME + " <= 10"))
                .contains("ix_products_volume");
        assertThat(plan("product_options o", Sizes.OF_OPTION + " IN ('999')"))
                .contains("ix_product_options_size");
    }

    /** 상품이 적으면 DB가 색인보다 표를 읽는 것을 고른다. 쓸 수 있는지만 보게 표를 읽는 것을 비싸게 매긴다. */
    private String plan(String table, String where) {
        return new TransactionTemplate(transactions)
                .execute(status -> {
                    jdbc.sql("SET LOCAL enable_seqscan = off").update();
                    return String.join(
                            "\n",
                            jdbc.sql("EXPLAIN SELECT 1 FROM " + table + " WHERE " + where)
                                    .query(String.class)
                                    .list());
                });
    }

    private List<JsonNode> pages(String sentence) {
        List<JsonNode> pages = new ArrayList<>(List.of(search(sentence)));
        while (!pages.getLast().path("next").isNull() && pages.size() < 10) {
            pages.add(more(sentence, pages.getLast().path("next").asText()));
        }
        return pages;
    }

    private JsonNode search(String sentence) {
        Answer answer = visitor.get("/api/search?q=" + encoded(sentence));
        assertThat(answer.status()).as(sentence).isEqualTo(200);
        return answer.data();
    }

    private JsonNode more(String sentence, String after) {
        Answer answer = ask(sentence, after);
        assertThat(answer.status()).as(sentence + after).isEqualTo(200);
        return answer.data();
    }

    private Answer ask(String sentence, String after) {
        return visitor.get("/api/search?q=" + encoded(sentence) + "&after=" + encoded(after));
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private long logs(String sentence) {
        return jdbc.sql("SELECT count(*) FROM search_logs WHERE sentence = :sentence")
                .param("sentence", sentence)
                .query(Long.class)
                .single();
    }

    private Product product(String kind) {
        return fixtures.searchable(kind, null, 1_000, 1);
    }

    private List<Product> many(int count, String kind, int stock, String... tags) {
        return IntStream.range(0, count)
                .mapToObj(i -> fixtures.searchable(kind, null, 1_000, stock, tags))
                .toList();
    }

    private void remove(Product product) {
        jdbc.sql("DELETE FROM product_options WHERE product_id = :id")
                .param("id", product.id())
                .update();
        jdbc.sql("DELETE FROM products WHERE id = :id").param("id", product.id()).update();
    }

    private Product answered(Product product, String details) {
        jdbc.sql("UPDATE products SET details = :details::jsonb WHERE id = :id")
                .param("details", details)
                .param("id", product.id())
                .update();
        return product;
    }

    private Product tagged(Product product, String... tags) {
        jdbc.sql("UPDATE products SET tags = :tags WHERE id = :id")
                .param("tags", tags)
                .param("id", product.id())
                .update();
        return product;
    }

    private static String weight(String value, String unit, int grams) {
        return "{\"weight\": {\"value\": %s, \"unit\": \"%s\", \"g\": %d}}"
                .formatted(value, unit, grams);
    }

    private Product named(Product product, String name) {
        jdbc.sql("UPDATE products SET name = :name WHERE id = :id")
                .param("name", name)
                .param("id", product.id())
                .update();
        return product;
    }

    /**
     * @param written "색:크기:재고"
     */
    private Product options(Product product, String... written) {
        jdbc.sql("DELETE FROM product_options WHERE product_id = :id")
                .param("id", product.id())
                .update();
        for (String each : written) {
            String[] option = each.split(":");
            jdbc.sql(
                            """
                            INSERT INTO product_options (product_id, color, size, stock)
                            VALUES (:id, :color, :size, :stock)
                            """)
                    .param("id", product.id())
                    .param("color", option[0])
                    .param("size", option[1])
                    .param("stock", Integer.parseInt(option[2]))
                    .update();
        }
        List<String> colors =
                vocabulary.colorsIn(Stream.of(written).map(each -> each.split(":")[0]).toList());
        jdbc.sql("UPDATE products SET colors = :colors WHERE id = :id")
                .param("colors", colors.toArray(String[]::new))
                .param("id", product.id())
                .update();
        return product;
    }

    private static List<Long> newestFirst(List<Product> products) {
        List<Long> ids = new ArrayList<>(products.stream().map(Product::id).toList());
        Collections.reverse(ids);
        return ids;
    }

    private static List<Long> ids(JsonNode found) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .map(product -> product.path("id").asLong())
                .toList();
    }

    private static List<Boolean> similar(JsonNode found) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .map(product -> product.path("similar").asBoolean())
                .toList();
    }

    /** 이 상품들만 나온 순서대로 골라 그 칸을 읽는다. */
    private static List<String> told(JsonNode found, List<Product> products, String field) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .filter(product ->
                        products.stream()
                                .anyMatch(mine -> mine.id() == product.path("id").asLong()))
                .map(product -> product.path(field).asText())
                .toList();
    }
}
