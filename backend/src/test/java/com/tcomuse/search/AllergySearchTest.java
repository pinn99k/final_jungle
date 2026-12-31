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
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 먹으면 안 되는 재료를 말한 검색(#215). DB를 다른 시험과 함께 쓰므로 시험마다 다른 종류의 상품을 만든다. */
@IntegrationTest
class AllergySearchTest {

    private static final String CHECK = " 적힌 상품은 뺐어요. 안 적혀 있어도 들어 있을 수 있으니 사기 전에 재료를 꼭 확인해 주세요.";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser visitor;

    @BeforeEach
    void visit() {
        visitor = Browser.visit(port);
    }

    @Test
    @DisplayName("T-215-7 못 먹는 재료가 어디에든 적힌 상품과 재료를 모르는 상품은 빼고, 남은 것도 맞다고 하지 않는다")
    void leavesOutWrittenIngredients() {
        Product oats = food("시리얼", "귀리 시리얼", "귀리 90%, 설탕", "해당 없음", null);
        food("시리얼", "바삭 시리얼", "귀리 80%, 호두 3%", "호두 함유", null);
        food("시리얼", "고소한 시리얼", "귀리 90%", "견과류를 쓴 제품과 같은 시설에서 만들어요.", null);
        food("시리얼", "아몬드 시리얼", "귀리 90%", "해당 없음", null);
        food("시리얼", "담백 시리얼", "귀리 90%", "해당 없음", "캐슈넛을 갈아 넣었어요.");
        Product unknown = fixtures.searchable("시리얼", null, 1_000, 1);
        fixtures.liveBroadcast(Instant.now(), oats);

        for (String sentence :
                List.of(
                        "견과류 알레르기 있어요 시리얼",
                        "견과류알러지 시리얼",
                        "견과류에 알레르기가 있어서 시리얼 찾아요",
                        "견과류 못 먹어요 시리얼",
                        "견과류 못 드시는 할머니 시리얼",
                        "견과류 없는 시리얼",
                        "견과류 안 들어간 시리얼",
                        "견과류 들어있지 않은 시리얼",
                        "견과류 무첨가 시리얼",
                        "견과류 들어간 것 빼고 시리얼",
                        "견과류 들어있는 거 말고 시리얼",
                        "견과류 들어가면 안 돼요 시리얼",
                        "견과류 먹으면 두드러기 나요 시리얼",
                        "견과류 피해야 해요 시리얼",
                        "견과류 빼고 시리얼",
                        "견과류 싫어하는 아이 시리얼",
                        "견과류 없는 거 아니면 안 돼요 시리얼",
                        "알레르기 있어요 견과류 시리얼",
                        "견과류 안 돼요 시리얼",
                        "견과류를 먹을 수 없어요 시리얼",
                        "견과류 성분이 없는 시리얼",
                        "견과류가 함유되지 않은 시리얼",
                        "견과류 함유 안 된 시리얼",
                        "견과류 뺀 시리얼",
                        "견과류 금지 시리얼",
                        "시리얼 추천해줘 견과류 알레르기 있어요")) {
            JsonNode found = search(sentence);
            assertThat(ids(found)).as(sentence).containsExactly(oats.id());
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("caution").asText()).as(sentence).isEqualTo("견과류가" + CHECK);
            assertThat(found.path("ignored").isNull()).as(sentence).isTrue();
            assertThat(found.path("live").isNull()).as(sentence).isTrue();
            assertThat(broadcasts(sentence)).as(sentence).isEmpty();
        }
        assertThat(search("견과류 알레르기 있어요 시리얼").at("/products/0/reason").asText())
                .isEqualTo("찾는 것과 비슷한 시리얼이에요. 적힌 재료에 견과류가 없어요.");
        for (String sentence : List.of("시리얼", "견과류 말고 시리얼", "견과류 없는 거 말고 시리얼")) {
            assertThat(ids(search(sentence))).as(sentence).contains(unknown.id());
            assertThat(search(sentence).path("caution").isNull()).as(sentence).isTrue();
        }
    }

    @Test
    @DisplayName("T-215-7 이어서 말하거나 여럿을 말해도 모두 빼고, 순서와 가격을 골라도 빠져 있다")
    void keepsLeavingOut() {
        Product plain = food("케이크", "쌀 케이크", "쌀, 설탕", "해당 없음", null);
        food("케이크", "치즈 케이크", "크림치즈(우유), 달걀", "우유, 달걀 함유", null);
        food("케이크", "머랭 케이크", "난백, 설탕", "달걀 함유", null);
        Product shrimp = food("케이크", "새우 케이크", "새우, 쌀", "새우 함유", null);

        for (JsonNode found :
                List.of(
                        search("케이크", "우유랑 계란 못 먹어요", "갑각류 알레르기도 있어요"),
                        search("우유, 계란, 새우 알레르기 있어요", "케이크"),
                        search("케이크", "우유랑 계란이랑 새우 빼고"),
                        search("케이크", "우유 계란 새우는 안 돼요"),
                        search("우유 계란 새우 알레르기 있는 아이 케이크"))) {
            assertThat(ids(found)).containsExactly(plain.id());
        }
        assertThat(ids(get("q=" + encoded("우유 계란 알레르기 케이크") + "&sort=PRICE_LOW&maxPrice=5000")))
                .containsExactly(shrimp.id(), plain.id());
        assertThat(ids(search("복숭아 알레르기 케이크"))).hasSize(4);
    }

    @Test
    @DisplayName("T-215-7 표시에 흔히 적는 모양이면 붙여 썼어도 빼고, 다른 곳을 보라고만 적었으면 모르는 것으로 본다")
    void readsLabels() {
        food("두부", "한 모", "해당 없음", "해당 없음", null);
        assertThat(ids(search("대두 알레르기 두부"))).isEmpty();
        food("잼", "하나", "설탕", "대두,밀함유", null);
        food("잼", "둘", "설탕", "난류 함유", null);
        food("잼", "셋", "설탕, 게추출물", "굴함유", null);
        food("잼", "넷", "상세페이지 참조", "상세페이지 참조", null);
        assertThat(ids(search("밀 알레르기 잼"))).hasSize(2);
        assertThat(ids(search("달걀 알레르기 잼"))).hasSize(2);
        assertThat(ids(search("게 알레르기 잼"))).hasSize(2);
        assertThat(ids(search("조개 알레르기 잼"))).hasSize(2);
    }

    @Test
    @DisplayName("T-215-7 고른 가격 때문에 없으면 재료 때문이라고 하지 않는다")
    void doesNotBlameIngredientsForPrice() {
        food("음료", "보리차", "보리", "해당 없음", null);
        assertThat(get("q=" + encoded("우유 알레르기 음료") + "&maxPrice=1").path("caution").asText())
                .isEqualTo("우유가" + CHECK);
    }

    @Test
    @DisplayName("T-215-7 남는 상품이 없으면 재료 때문이라고 하고, 찾는 것을 모르면 되묻는다")
    void tellsWhyNothingIsLeft() {
        food("젓갈", "새우젓", "새우 80%, 소금", "새우 함유", null);

        JsonNode nothing = search("갑각류 알레르기 있어요 젓갈");
        assertThat(nothing.path("match").asText()).isEqualTo("NONE");
        assertThat(nothing.path("caution").asText())
                .isEqualTo("갑각류가 적힌 상품과 재료를 적지 않은 상품을 빼니 남은 것이 없어요.");
        for (String sentence : List.of("땅콩 알레르기 있어요", "우유 계란 알레르기 있어요", "우유랑 갑각류 못 먹어요")) {
            JsonNode found = search(sentence);
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("NONE");
            assertThat(found.path("caution").asText()).contains("무엇을 찾는지도 함께 적어 주세요.");
        }
    }

    @Test
    @DisplayName("T-215-8 무슨 알레르기인지 모르면 음식을 맞다고 하지 않고, 먹는 이야기가 아니면 전처럼 찾는다")
    void readsOnlyFood() {
        Product honey = food("꿀", "아카시아꿀", "벌꿀 100%", "해당 없음", null);
        for (String sentence : List.of("알레르기 있어요 꿀", "알레르기 걱정 없는 꿀", "음식 알레르기 있는 아이 꿀")) {
            JsonNode found = search(sentence);
            assertThat(ids(found)).as(sentence).contains(honey.id());
            assertThat(found.path("match").asText()).as(sentence).isEqualTo("SIMILAR");
            assertThat(found.path("caution").asText())
                    .isEqualTo("무슨 알레르기인지 알아듣지 못했어요. 사기 전에 재료를 꼭 확인해 주세요.");
        }

        Product mask = fixtures.searchable("귀걸이", null, 1_000, 1);
        for (String sentence : List.of("꽃가루 알레르기 귀걸이", "우유 알레르기 귀걸이", "알러지케어 귀걸이", "저알러지 귀걸이")) {
            JsonNode found = search(sentence);
            assertThat(ids(found)).as(sentence).contains(mask.id());
            assertThat(found.path("caution").isNull()).as(sentence).isTrue();
        }
    }

    @Test
    @DisplayName("T-215-8 이름이 비슷한 다른 재료는 빼지 않는다")
    void doesNotConfuseIngredients() {
        Product dog =
                food(
                        "사료",
                        "메밀 사료",
                        "메밀, 코코아버터, 밀크씨슬, 물고기, 햄스터용, 땅콩",
                        "해당 없음",
                        "먹는 게 즐거운 글루텐 프리 사료예요. 도넛 모양이라 깨끗하고 밀도가 높아요.");
        for (String allergy : List.of("밀", "글루텐", "우유", "게", "대두", "돼지고기", "고기", "호두", "참깨")) {
            assertThat(ids(search(allergy + " 알레르기 강아지 사료"))).as(allergy).containsExactly(dog.id());
        }
        for (String allergy : List.of("메밀", "땅콩", "견과류")) {
            assertThat(ids(search(allergy + " 알레르기 강아지 사료"))).as(allergy).isEmpty();
        }
    }

    @Test
    @DisplayName("T-215-7 제목이나 쇼호스트 이름으로 찾은 방송에서도 못 먹는 재료가 적힌 상품은 빼고, 남는 상품이 없으면 방송도 뺀다")
    void excludesAllergenFromNamedBroadcasts() {
        Product shrimp = food("반찬", "새우젓", "새우 80%, 소금", "새우 함유", null);
        Product pollack = food("반찬", "명란젓", "명란 80%, 소금", "해당 없음", null);
        jdbc.sql("UPDATE products SET company_id = :company WHERE id = :id")
                .param("company", shrimp.companyId())
                .param("id", pollack.id())
                .update();
        Product sameCompanyPollack =
                new Product(pollack.id(), pollack.optionId(), pollack.price(), shrimp.companyId());
        Broadcast onlyShrimp = fixtures.liveBroadcast(Instant.now(), shrimp);
        jdbc.sql("UPDATE broadcasts SET title = :title WHERE id = :id")
                .param("title", "새우 없는 포구잔치")
                .param("id", onlyShrimp.getId())
                .update();
        Broadcast mixed = fixtures.liveBroadcast(Instant.now(), shrimp, sameCompanyPollack);
        jdbc.sql("UPDATE broadcasts SET title = :title WHERE id = :id")
                .param("title", "새우 없는 모둠잔치")
                .param("id", mixed.getId())
                .update();
        String onlyHost = "새우호스트" + onlyShrimp.getId();
        String mixedHost = "모둠호스트" + mixed.getId();
        jdbc.sql(
                        "UPDATE members SET nickname = :name WHERE id = (SELECT host_id FROM broadcasts WHERE id = :id)")
                .param("name", onlyHost)
                .param("id", onlyShrimp.getId())
                .update();
        jdbc.sql(
                        "UPDATE members SET nickname = :name WHERE id = (SELECT host_id FROM broadcasts WHERE id = :id)")
                .param("name", mixedHost)
                .param("id", mixed.getId())
                .update();

        // 1. 새우젓만 파는 방송을 제목으로 찾기: 못 먹는 재료가 걸리면 방송도 빠진다.
        assertThat(broadcastIds(broadcasts("새우 없는 포구잔치"))).isEmpty();
        // 2. 새우젓과 명란젓을 함께 파는 방송을 제목으로 찾기: 명란젓을 대표 상품으로 보인다.
        JsonNode mixedByTitle = broadcasts("새우 없는 모둠잔치");
        assertThat(broadcastIds(mixedByTitle)).containsExactly(mixed.getId());
        assertThat(mixedByTitle.at("/0/product/name").asText()).isEqualTo("명란젓");
        // 3. 쇼호스트 이름으로 찾기: 새우젓만 파는 방송은 빠지고, 함께 파는 방송은 명란젓으로 보인다.
        assertThat(broadcastIds(broadcasts("새우 알레르기 " + onlyHost))).isEmpty();
        JsonNode mixedByHost = broadcasts("새우 알레르기 " + mixedHost);
        assertThat(broadcastIds(mixedByHost)).containsExactly(mixed.getId());
        assertThat(mixedByHost.at("/0/product/name").asText()).isEqualTo("명란젓");
        // 4. 재료를 말하지 않으면 전과 같다.
        JsonNode plainOnly = broadcasts("포구잔치");
        assertThat(broadcastIds(plainOnly)).containsExactly(onlyShrimp.getId());
        assertThat(plainOnly.at("/0/product/name").asText()).isEqualTo("새우젓");
        JsonNode plainMixed = broadcasts("모둠잔치");
        assertThat(broadcastIds(plainMixed)).containsExactly(mixed.getId());
        assertThat(plainMixed.at("/0/product/name").asText()).isEqualTo("새우젓");
        assertThat(broadcastIds(broadcasts(onlyHost))).containsExactly(onlyShrimp.getId());
        assertThat(broadcasts(mixedHost).at("/0/product/name").asText()).isEqualTo("새우젓");
    }

    /** 원재료와 알레르기 칸을 적은 상품. */
    private Product food(
            String kind, String name, String ingredients, String safety, String description) {
        Product product = fixtures.searchable(kind, null, 1_000, 1);
        jdbc.sql(
                        """
                        UPDATE products SET name = :name, description = :description,
                            details = jsonb_build_object('ingredients', :ingredients, 'safety', :safety)
                        WHERE id = :id
                        """)
                .param("name", name)
                .param("description", description, java.sql.Types.VARCHAR)
                .param("ingredients", ingredients)
                .param("safety", safety)
                .param("id", product.id())
                .update();
        return product;
    }

    private JsonNode search(String sentence, String... more) {
        return get(params(sentence, more));
    }

    private JsonNode get(String params) {
        Answer answer = visitor.get("/api/search?" + params);
        assertThat(answer.status()).as(params).isEqualTo(200);
        return answer.data();
    }

    private JsonNode broadcasts(String sentence) {
        return visitor.get("/api/search/broadcasts?" + params(sentence)).data();
    }

    private static String params(String sentence, String... more) {
        StringBuilder params = new StringBuilder("q=").append(encoded(sentence));
        Stream.of(more).forEach(each -> params.append("&more=").append(encoded(each)));
        return params.toString();
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static List<Long> ids(JsonNode found) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }

    private static List<Long> broadcastIds(JsonNode found) {
        return StreamSupport.stream(found.spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }
}
