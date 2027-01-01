package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 찾은 뒤에 좁히기, 줄 세우기, 방송 찾기(#353). DB를 다른 시험과 함께 쓰므로 시험마다 다른 종류의 상품을 만든다. */
@IntegrationTest
class NarrowSearchTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    private Browser visitor;

    @BeforeEach
    void visit() {
        visitor = Browser.visit(port);
    }

    @Test
    @DisplayName("T-353-7 이어서 말한 색은 앞의 색과 함께 찾고, 말고라고 한 색은 뺀다")
    void keepsBothColors() {
        Product black = fixtures.searchable("모자", "검은색", 1_000, 1);
        Product white = fixtures.searchable("모자", "흰색", 1_000, 1);
        Product red = fixtures.searchable("모자", "빨간색", 1_000, 1);

        assertThat(ids(search("검은색 모자"))).containsExactly(black.id());
        JsonNode both = search("검은색 모자", "흰색");
        assertThat(both.path("match").asText()).isEqualTo("EXACT");
        assertThat(ids(both)).containsExactly(white.id(), black.id());
        assertThat(told(both, "reason")).containsExactly("흰색 모자예요.", "검은색 모자예요.");
        assertThat(ids(search("검은색 모자", "검은색 말고 흰색"))).containsExactly(white.id());
        assertThat(ids(search("검은색 말고 모자", "검은색"))).as("나중 말을 따른다").containsExactly(black.id());
        assertThat(ids(search("모자", "흰색,빨간색,흰색,빨간색,흰색,빨간색")))
                .as("쉼표로 자르면 여섯 번 말한 것이 된다")
                .containsExactly(red.id(), white.id());
        colors(red, "검은색", "흰색");
        assertThat(told(search("검은색 모자", "검은색 말고 흰색"), "reason"))
                .as("뺀 색은 까닭에도 적지 않는다")
                .containsExactly("흰색 모자예요.", "흰색 모자예요.");
    }

    @Test
    @DisplayName("T-353-7 가격은 나중 것으로 바꾸고, 한쪽 끝만 말하면 앞의 다른 끝은 남긴다")
    void followsLaterPrice() {
        Product cheap = fixtures.searchable("코펠", null, 20_000, 1);
        Product middle = fixtures.searchable("코펠", null, 40_000, 1);
        Product dear = fixtures.searchable("코펠", null, 90_000, 1);

        assertThat(ids(search("코펠 5만원 이하", "10만원 이하")))
                .containsExactly(dear.id(), middle.id(), cheap.id());
        assertThat(ids(search("코펠", "그중에 5만원 이하", "3만원 이상"))).containsExactly(middle.id());
    }

    @Test
    @DisplayName("T-353-7 혼자서는 뜻을 알 수 없는 말을 앞에서 찾던 종류로 읽는다")
    void readsMoreWithKind() {
        Product small = option(fixtures.searchable("장갑", null, 1_000, 1), "검정", "S", 1);
        Product large = option(fixtures.searchable("장갑", null, 1_000, 1), "검정", "L", 1);

        assertThat(ids(search("장갑", "L"))).containsExactly(large.id());
        assertThat(ids(search("장갑", "L", "S"))).containsExactly(large.id(), small.id());
    }

    @Test
    @DisplayName("T-353-7 다른 종류를 이어서 말하면 함께 찾고, 앞의 종류에 드는 것이면 그것만 찾는다")
    void addsAnotherKind() {
        Product boots = fixtures.searchable("골프화", null, 1_000, 1);
        Product dress = named(fixtures.searchable("한복", null, 1_000, 1), "아이 한복");
        Product suit = named(fixtures.searchable("정장", null, 1_000, 1), "롱 정장");

        assertThat(ids(search("한복", "정장"))).containsExactly(suit.id(), dress.id());
        assertThat(ids(search("신발", "골프화"))).containsExactly(boots.id());
        assertThat(ids(search("한복", "정장", "한복 말고"))).containsExactly(suit.id());
        Product white = fixtures.searchable("정장", "흰색", 1_000, 1);
        assertThat(ids(search("한복", "정장", "흰색"))).containsExactly(white.id());
    }

    @Test
    @DisplayName("T-353-7 롱패딩에 코트를 더하면 숏패딩은 빼고, 코트에는 코트라고 적는다")
    void keepsPartOfKind() {
        Product shorter = named(fixtures.searchable("패딩", null, 1_000, 1), "숏패딩");
        Product longer = named(fixtures.searchable("패딩", null, 1_000, 1), "롱패딩");
        Product coat = named(fixtures.searchable("코트", null, 1_000, 1), "울 하프");

        JsonNode found = search("롱패딩", "코트");

        assertThat(ids(found)).contains(longer.id(), coat.id()).doesNotContain(shorter.id());
        assertThat(reasonOf(found, longer)).isEqualTo("롱패딩이에요.");
        assertThat(reasonOf(found, coat)).isEqualTo("코트예요.");
        assertThat(ids(search("패딩", "코트", "롱패딩"))).containsExactlyInAnyOrderElementsOf(ids(found));
        assertThat(ids(search("패딩", "롱"))).contains(longer.id()).doesNotContain(shorter.id());
    }

    @Test
    @DisplayName("T-353-7 앞의 종류를 꾸미는 말이면 꾸민 종류만 찾는다")
    void narrowsToModifiedKind() {
        Product gloves = fixtures.searchable("장갑", null, 1_000, 1);
        Product rubber = fixtures.searchable("고무장갑", "검은색", 1_000, 1);
        fixtures.searchable("고무장갑", "흰색", 1_000, 1);

        assertThat(ids(search("장갑"))).contains(gloves.id());
        assertThat(ids(search("장갑", "고무"))).contains(rubber.id()).doesNotContain(gloves.id());
        assertThat(ids(search("장갑", "고무", "검은색"))).containsExactly(rubber.id());
    }

    @Test
    @DisplayName("T-353-7 앞에서 찾던 것을 말고라고 하면 빼고, 그 뒤에 다른 말을 더해도 되살리지 않는다")
    void forgetsWhatIsNotWanted() {
        Product abalone = named(fixtures.searchable("해산물", "빨간색", 1_000, 1), "완도 전복");
        Product shrimp = named(fixtures.searchable("해산물", "빨간색", 1_000, 1), "흰다리새우");

        assertThat(told(search("전복", "새우"), "reason")).containsExactly("새우예요.", "전복이에요.");
        for (String[] more : new String[][] {{"전복 말고"}, {"전복 말고", "빨간색"}, {"전복 말고", "새우"}}) {
            JsonNode found = search("전복", more);
            assertThat(found.path("match").asText()).isEqualTo("EXACT");
            assertThat(ids(found)).containsExactly(shrimp.id());
        }
        assertThat(ids(search("전복", "전복 말고", "전복"))).containsExactly(abalone.id());
        assertThat(ids(search("해산물", "해산물 말고"))).isEmpty();
        assertThat(ids(search("해산물", "해산물 말고", "해산물"))).contains(shrimp.id(), abalone.id());
    }

    @Test
    @DisplayName("T-353-7 모르는 말이 든 문장에서 종류의 하나를 빼도 찾고, 그다음 말도 앞의 종류로 읽는다")
    void keepsKindWordsAfterNot() {
        Product sandals = fixtures.searchable("샌들", null, 1_000, 1);
        Product rain = fixtures.searchable("장화", null, 1_000, 1);

        JsonNode found = search("뿡뿡이 신발", "샌들 말고");

        assertThat(ids(found)).contains(rain.id()).doesNotContain(sandals.id());
        assertThat(found.path("ignored").asText()).isEqualTo("'뿡뿡이'는 알아듣지 못해서 신발로 찾았어요.");
        assertThat(search("뿡뿡이 전복", "전복 말고").path("match").isTextual()).isTrue();
    }

    @Test
    @DisplayName("T-353-7 뺀 가격대 안의 가격을 나중에 말하면 나중 것을 따른다")
    void followsLaterPriceInsideNot() {
        Product forty = fixtures.searchable("버너", null, 45_000, 1);
        Product fifty = fixtures.searchable("버너", null, 50_000, 1);
        Product ninety = fixtures.searchable("버너", null, 90_000, 1);

        assertThat(ids(search("버너", "5만원 말고"))).containsExactly(ninety.id());
        assertThat(ids(search("버너", "5만원 말고", "4만원대"))).containsExactly(forty.id());
        assertThat(ids(search("버너", "5만원 말고", "10만원 이하"))).containsExactly(ninety.id());
        assertThat(ids(search("5만원대 버너"))).containsExactly(fifty.id());
        JsonNode found = search("5만원대 버너", "5만원 말고");
        assertThat(ids(found)).containsExactly(ninety.id());
        assertThat(found.path("match").asText()).isEqualTo("EXACT");
    }

    @Test
    @DisplayName("T-353-8 색도 크기도 있지만 함께 가진 옵션은 없는 상품을 빠뜨리지 않는다")
    void keepsProductWithSeparateOptions() {
        Product both = option(fixtures.searchable("반바지", "남색", 1_000, 1), "네이비", "L", 1);
        colors(both, "검은색", "남색");
        jdbc.sql(
                        "INSERT INTO product_options (product_id, color, size, stock) VALUES (:id, '검정', 'M', 1)")
                .param("id", both.id())
                .update();

        JsonNode found = search("네이비 M 반바지");

        assertThat(found.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(ids(found)).containsExactly(both.id());
    }

    @Test
    @DisplayName("T-353-9 버튼으로 고른 가격을 벗어난 상품의 방송은 틀지 않는다")
    void playsWithinChosenPrice() {
        Product dear = named(fixtures.searchable("아령", null, 90_000, 1), "비싼 아령");
        fixtures.searchable("아령", null, 10_000, 1);
        broadcast("아령 방송", "LIVE", "1 hour", null, dear);

        assertThat(search("아령").at("/live/product/id").asLong()).isEqualTo(dear.id());
        JsonNode cheaper = get(params("아령") + "&maxPrice=20000");
        assertThat(cheaper.path("match").asText()).isEqualTo("EXACT");
        assertThat(cheaper.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-353-10 이름과 제목에 빈칸이나 부호가 있어도 적은 그대로 찾는다")
    void findsNamesWithSpaces() {
        long live = broadcast("[단독] 뿡빵 특가, 50% 할인!", "LIVE", "1 hour", null, wanted("난로"));
        for (String name : List.of("뿡빵 지기" + live, "bb.ang_" + live)) {
            jdbc.sql(
                            "UPDATE members SET nickname = :name WHERE id = (SELECT host_id FROM broadcasts WHERE id = :id)")
                    .param("name", name)
                    .param("id", live)
                    .update();
            assertThat(idsOf(broadcasts(name))).as(name).containsExactly(live);
        }
        assertThat(idsOf(broadcasts("[단독] 뿡빵 특가, 50% 할인!"))).containsExactly(live);
        assertThat(broadcasts("abb.ang_" + live)).isEmpty();
    }

    @Test
    @DisplayName("T-353-7 빈 말, 긴 말, 여섯 번째 말은 400이고, 기록에는 이어 붙인 앞의 100자만 남긴다")
    void refusesTooMuch() {
        assertThat(visitor.get("/api/search?q=" + encoded("모자") + "&more=%20").status())
                .isEqualTo(400);
        assertThat(ask("모자", "가".repeat(101)).status()).isEqualTo(400);
        assertThat(ask("모자", "1", "2", "3", "4", "5", "6").status()).isEqualTo(400);
        String longest = "가".repeat(99);

        search("모자", longest);

        assertThat(
                        jdbc.sql("SELECT count(*) FROM search_logs WHERE sentence = :sentence")
                                .param("sentence", "모자 " + longest.substring(2))
                                .query(Long.class)
                                .single())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("T-353-8 모두 맞는 것이 없으면 사이즈가 맞는 것이 색이 맞는 것보다 먼저다")
    void sizeBeforeColor() {
        Product soldOut = option(fixtures.searchable("청바지", "남색", 1_000, 1), "네이비", "M", 0);
        Product size = option(fixtures.searchable("청바지", "검은색", 1_000, 1), "검정", "M", 1);
        Product noSize = option(fixtures.searchable("청바지", "검은색", 1_000, 1), "검정", "M", 0);
        Product neither = option(fixtures.searchable("청바지", "검은색", 1_000, 1), "검정", "L", 1);
        Product color = option(fixtures.searchable("청바지", "남색", 1_000, 1), "네이비", "L", 1);

        // 품절이어도 모두 맞는 것이 있으면 그것이 찾는 것이다.
        assertThat(ids(search("네이비 M 청바지"))).containsExactly(soldOut.id());
        jdbc.sql("DELETE FROM product_options WHERE product_id = :id")
                .param("id", soldOut.id())
                .update();
        option(soldOut, "네이비", "S", 1);

        JsonNode found = search("네이비 M 청바지");

        assertThat(found.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(ids(found))
                .containsExactly(size.id(), color.id(), soldOut.id(), neither.id(), noSize.id());
        assertThat(told(found, "reason"))
                .containsExactly(
                        "찾는 것과 비슷한 청바지예요. 크기는 맞아요.",
                        "찾는 것과 비슷한 남색 청바지예요.",
                        "찾는 것과 비슷한 남색 청바지예요.",
                        "찾는 것과 비슷한 청바지예요.",
                        "찾는 것과 비슷한 청바지예요.");
    }

    @Test
    @DisplayName("T-353-8 가격, 색, 태그의 차례로 맞는 것부터 주고, 이어 읽어도 빠지거나 겹치지 않는다")
    void priceThenColorThenTag() {
        Product none = fixtures.searchable("원피스", "검은색", 90_000, 1);
        Product tag = fixtures.searchable("원피스", "검은색", 90_000, 1, "하객용");
        Product color = fixtures.searchable("원피스", "빨간색", 90_000, 1);
        Product price = fixtures.searchable("원피스", "검은색", 20_000, 1);
        List<Product> both =
                IntStream.range(0, 21)
                        .mapToObj(i -> fixtures.searchable("원피스", "빨간색", 90_000, 1, "하객용"))
                        .toList();
        String sentence = "빨간 하객용 원피스 3만원 이하";
        List<Long> expected = new ArrayList<>(List.of(price.id()));
        both.reversed().forEach(each -> expected.add(each.id()));
        expected.addAll(List.of(color.id(), tag.id(), none.id()));

        JsonNode first = search(sentence);
        JsonNode next = get(params(sentence) + "&after=" + first.path("next").asText());

        List<Long> found = new ArrayList<>(ids(first));
        found.addAll(ids(next));
        assertThat(found).containsExactlyElementsOf(expected);
        assertThat(first.at("/products/0/reason").asText()).isEqualTo("찾는 것과 비슷한 원피스예요. 가격은 맞아요.");
        assertThat(first.path("live").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-353-9 고른 순서로 놓되 맞는 것이 비슷한 것보다 먼저고, 이어 읽어도 빠지거나 겹치지 않는다")
    void sortsWithinFits() {
        List<Product> warm = new ArrayList<>();
        for (int i = 0; i < 22; i++) {
            warm.add(fixtures.searchable("가디건", null, 50_000 + i % 2, i % 3, "두꺼운"));
        }
        Product cheapest = fixtures.searchable("가디건", null, 100, 1);
        Product dearest = fixtures.searchable("가디건", null, 900_000, 1);
        String sentence = "두꺼운 가디건";

        assertThat(all(sentence, "&sort=PRICE_LOW"))
                .containsExactlyElementsOf(
                        sorted(warm, true, List.of(cheapest.id(), dearest.id())));
        assertThat(all(sentence, "&sort=PRICE_HIGH"))
                .containsExactlyElementsOf(
                        sorted(warm, false, List.of(dearest.id(), cheapest.id())));
        buy(warm.get(3), "8 days");
        buy(warm.get(3), "8 days");
        buy(warm.get(5), "1 day");
        assertThat(all(sentence, "&sort=POPULAR"))
                .startsWith(warm.get(3).id(), warm.get(5).id(), warm.getLast().id())
                .hasSize(24)
                .doesNotHaveDuplicates();
        assertThat(all(sentence, "&sort=TRENDING"))
                .startsWith(warm.get(5).id(), warm.getLast().id());
        assertThat(all(sentence, "&sort=NEWEST"))
                .startsWith(warm.getLast().id())
                .endsWith(dearest.id(), cheapest.id());
    }

    @Test
    @DisplayName("T-353-9 결제하지 않은 주문은 문장 검색의 인기순에서도 세지 않는다")
    void skipsUnpaidOrders() {
        Product pending = fixtures.searchable("토스터", null, 30_000, 1);
        Product unpaid = fixtures.searchable("토스터", null, 30_000, 1);
        Product paid = fixtures.searchable("토스터", null, 30_000, 1);
        Product newestUnsold = fixtures.searchable("토스터", null, 30_000, 1);
        buyWithStatus(pending, "PENDING");
        buyWithStatus(pending, "PENDING");
        buyWithStatus(unpaid, "UNPAID");
        buyWithStatus(unpaid, "UNPAID");
        buyWithStatus(paid, "PAID");

        for (String sort : List.of("POPULAR", "TRENDING")) {
            assertThat(all("토스터", "&sort=" + sort))
                    .as(sort)
                    .containsExactly(paid.id(), newestUnsold.id(), unpaid.id(), pending.id());
        }
    }

    @Test
    @DisplayName("T-353-9 버튼으로 고른 가격은 맞는 것이 없어도 풀지 않고, 기록하지 않는다")
    void neverLoosensChosenPrice() {
        Product blue = fixtures.searchable("헬멧", "파란색", 20_000, 1);
        Product red = fixtures.searchable("헬멧", "빨간색", 80_000, 1);

        assertThat(ids(search("빨간 헬멧"))).containsExactly(red.id());
        JsonNode cheaper = get(params("빨간 헬멧") + "&maxPrice=20000");
        assertThat(cheaper.path("match").asText()).isEqualTo("SIMILAR");
        assertThat(ids(cheaper)).containsExactly(blue.id());
        assertThat(cheaper.path("id").isNull()).isTrue();
        JsonNode nothing = get(params("빨간 헬멧") + "&minPrice=90000");
        assertThat(nothing.path("match").asText()).isEqualTo("NONE");
        assertThat(ids(get(params("헬멧 5만원 이하") + "&minPrice=80000"))).containsExactly(red.id());
    }

    @Test
    @DisplayName("T-353-9 없는 순서와 숫자가 아닌 가격은 400이다")
    void refusesWrongChoice() {
        for (String wrong :
                List.of("sort=CHEAP", "sort=", "minPrice=1.5", "maxPrice=99999999999")) {
            int expected = wrong.equals("sort=") ? 200 : 400;
            assertThat(visitor.get("/api/search?" + params("모자") + "&" + wrong).status())
                    .as(wrong)
                    .isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("T-353-10 방송 중, 시작 전, 끝난 방송을 차례로 주고 말에 맞는 상품을 앞에 보인다")
    void findsBroadcasts() {
        Product other = fixtures.product(5_000, 1);
        long ended = broadcast("끝난 방송", "ENDED", "3 hours", "HOST", other, wanted("향수"));
        long older = broadcast("먼저 만든 방송", "SCHEDULED", "6 days", null, wanted("향수"));
        long newer = broadcast("나중에 만든 방송", "SCHEDULED", "1 day", null, wanted("향수"));
        long live = broadcast("켜진 방송", "LIVE", "1 hour", null, other, wanted("향수"));
        long byAdmin = broadcast("운영자가 끝낸 방송", "ENDED", "1 hour", "OPERATOR", wanted("향수"));
        long deleted = broadcast("다시보기를 지운 방송", "ENDED", "1 hour", "HOST", wanted("향수"));
        jdbc.sql("UPDATE broadcasts SET replay_deleted_at = now() WHERE id = :id")
                .param("id", deleted)
                .update();
        long forgotten = broadcast("잊은 방송", "SCHEDULED", "8 days", null, wanted("향수"));
        long another = broadcast("다른 것을 파는 방송", "LIVE", "1 hour", null, wanted("난로"));

        JsonNode found = broadcasts("향수 500원 이하");

        assertThat(idsOf(found))
                .containsExactly(live, newer, older, ended)
                .doesNotContain(byAdmin, deleted, forgotten, another);
        assertThat(found.at("/0/status").asText()).isEqualTo("LIVE");
        assertThat(found.at("/0/product/name").asText()).isEqualTo("시험 향수");
        assertThat(found.at("/0/hostId").asLong()).isPositive();
        assertThat(idsOf(broadcasts("향수", "난로")).getFirst()).as("이어서 말한 것도 찾는다").isEqualTo(another);
        assertThat(idsOf(broadcasts("향수 뿡뿡이"))).as("모르는 말이 있으면 믿지 않는다").isEmpty();
    }

    @Test
    @DisplayName("T-353-10 제목이나 쇼호스트의 이름으로도 찾고, 상품이 없는 방송은 주지 않는다")
    void findsByTitleAndHost() {
        String title = "뿡뿡이네 연말 잔치";
        Product first = named(fixtures.product(5_000, 1), "먼저 담은 상품");
        long live = broadcast(title, "LIVE", "1 hour", null, first, wanted("난로"));
        broadcast(title, "SCHEDULED", "1 hour", null);
        String host = "호스트" + live;
        jdbc.sql(
                        "UPDATE members SET nickname = :name WHERE id = (SELECT host_id FROM broadcasts WHERE id = :id)")
                .param("name", host)
                .param("id", live)
                .update();

        assertThat(idsOf(broadcasts("연말잔치"))).containsExactly(live);
        assertThat(idsOf(broadcasts(host + " 방송"))).containsExactly(live);
        assertThat(broadcasts("연말잔치").at("/0/product/name").asText()).isEqualTo("먼저 담은 상품");
        assertThat(broadcasts(host + " 난로").findValuesAsText("name"))
                .contains("시험 난로")
                .doesNotContain("먼저 담은 상품");
        assertThat(idsOf(broadcasts("%"))).as("글자 그대로 찾는다").isEmpty();
    }

    private Product wanted(String kind) {
        return named(fixtures.searchable(kind, null, 1_000, 1), "시험 " + kind);
    }

    /**
     * @param ago 만들거나 켜거나 끝낸 때
     */
    private long broadcast(
            String title, String status, String ago, String endReason, Product... products) {
        long id =
                jdbc.sql(
                                """
                                INSERT INTO broadcasts (title, company_id, host_id, status, end_reason,
                                                        created_at, scheduled_at, started_at, ended_at)
                                SELECT :title, :company, :host, :status, :reason, at, at,
                                       CASE WHEN :status <> 'SCHEDULED' THEN at END,
                                       CASE WHEN :status = 'ENDED' THEN at END
                                FROM (SELECT now() - :ago::interval AS at) AS times RETURNING id
                                """)
                        .param("title", title)
                        .param("company", fixtures.member(Role.COMPANY))
                        .param("host", fixtures.member(Role.SHOWHOST))
                        .param("status", status)
                        .param("reason", endReason)
                        .param("ago", ago)
                        .query(Long.class)
                        .single();
        for (int i = 0; i < products.length; i++) {
            jdbc.sql("INSERT INTO broadcast_products VALUES (:broadcast, :product, :position)")
                    .param("broadcast", id)
                    .param("product", products[i].id())
                    .param("position", i + 1)
                    .update();
        }
        return id;
    }

    private void buy(Product product, String ago) {
        long order =
                jdbc.sql(
                                """
                                INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at)
                                VALUES (:buyer, :request, 1, now() - :ago::interval) RETURNING id
                                """)
                        .param("buyer", fixtures.member(Role.BUYER))
                        .param("request", UUID.randomUUID())
                        .param("ago", ago)
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity)
                        VALUES (:order, :option, '시험 상품', 1, 1)
                        """)
                .param("order", order)
                .param("option", product.optionId())
                .update();
    }

    private void buyWithStatus(Product product, String status) {
        long order =
                jdbc.sql(
                                """
                                INSERT INTO orders (buyer_id, request_id, total_amount, ordered_at, status, pay_until)
                                VALUES (:buyer, :request, 1, now() - INTERVAL '1 hour', :status,
                                        CASE WHEN :status = 'PENDING' THEN now() + INTERVAL '10 minutes' END)
                                RETURNING id
                                """)
                        .param("buyer", fixtures.member(Role.BUYER))
                        .param("request", UUID.randomUUID())
                        .param("status", status)
                        .query(Long.class)
                        .single();
        jdbc.sql(
                        """
                        INSERT INTO order_items (order_id, option_id, product_name, unit_price, quantity)
                        VALUES (:order, :option, '시험 상품', 1, 1)
                        """)
                .param("order", order)
                .param("option", product.optionId())
                .update();
    }

    /** 상품의 옵션을 이것 하나로 바꾼다. */
    private Product option(Product product, String color, String size, int stock) {
        jdbc.sql("DELETE FROM product_options WHERE product_id = :id")
                .param("id", product.id())
                .update();
        jdbc.sql(
                        """
                        INSERT INTO product_options (product_id, color, size, stock)
                        VALUES (:id, :color, :size, :stock)
                        """)
                .param("id", product.id())
                .param("color", color)
                .param("size", size)
                .param("stock", stock)
                .update();
        return product;
    }

    private void colors(Product product, String... colors) {
        jdbc.sql("UPDATE products SET colors = :colors WHERE id = :id")
                .param("colors", colors)
                .param("id", product.id())
                .update();
    }

    private Product named(Product product, String name) {
        jdbc.sql("UPDATE products SET name = :name WHERE id = :id")
                .param("name", name)
                .param("id", product.id())
                .update();
        return product;
    }

    /** 값의 차례로, 같으면 나중에 올린 것부터. */
    private List<Long> sorted(List<Product> products, boolean lowFirst, List<Long> rest) {
        List<Long> sorted = new ArrayList<>();
        for (int price : lowFirst ? List.of(50_000, 50_001) : List.of(50_001, 50_000)) {
            products.reversed().stream()
                    .filter(each -> each.price() == price)
                    .forEach(each -> sorted.add(each.id()));
        }
        sorted.addAll(rest);
        return sorted;
    }

    private List<Long> all(String sentence, String chosen) {
        List<Long> found = new ArrayList<>();
        String after = "";
        do {
            JsonNode page = get(params(sentence) + chosen + after);
            found.addAll(ids(page));
            JsonNode next = page.path("next");
            after = next.isNull() ? null : "&after=" + next.asText();
        } while (after != null && found.size() < 100);
        return found;
    }

    private JsonNode search(String sentence, String... more) {
        return get(params(sentence, more));
    }

    private JsonNode get(String params) {
        Answer answer = visitor.get("/api/search?" + params);
        assertThat(answer.status()).as(params).isEqualTo(200);
        return answer.data();
    }

    private Answer ask(String sentence, String... more) {
        return visitor.get("/api/search?" + params(sentence, more));
    }

    private JsonNode broadcasts(String sentence, String... more) {
        Answer answer = visitor.get("/api/search/broadcasts?" + params(sentence, more));
        assertThat(answer.status()).as(sentence).isEqualTo(200);
        return answer.data();
    }

    private static String params(String sentence, String... more) {
        StringBuilder params = new StringBuilder("q=").append(encoded(sentence));
        for (String each : more) {
            params.append("&more=").append(encoded(each));
        }
        return params.toString();
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static List<Long> ids(JsonNode found) {
        return idsOf(found.path("products"));
    }

    private static List<Long> idsOf(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(each -> each.path("id").asLong())
                .toList();
    }

    private static List<String> told(JsonNode found, String field) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .map(product -> product.path(field).asText())
                .toList();
    }

    private static String reasonOf(JsonNode found, Product product) {
        return StreamSupport.stream(found.path("products").spliterator(), false)
                .filter(each -> each.path("id").asLong() == product.id())
                .map(each -> each.path("reason").asText())
                .findFirst()
                .orElseThrow();
    }
}
