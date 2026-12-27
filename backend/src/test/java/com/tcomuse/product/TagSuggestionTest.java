package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.search.ProductTextReader;
import com.tcomuse.search.SearchVocabulary;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class TagSuggestionTest {

    private static final String PATH = "/api/products/tag-suggestions";

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private SearchVocabulary vocabulary;
    @Autowired private ProductTextReader reader;

    private long companyId;
    private Browser company;

    @BeforeEach
    void company() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
    }

    @Test
    @DisplayName("T-120 적은 글에서 태그를 찾아 근거와 함께 권하고, 상품은 만들지 않는다")
    void suggestsWithEvidence() {
        JsonNode tags =
                suggest(
                        Map.of(
                                "name", "오피스룩 토트백",
                                "material", "겉: 생활방수 원단, 안: 폴리에스터"));

        assertThat(tags).hasSize(2);
        assertThat(tags.get(0).path("tag").asText()).isEqualTo("출근용");
        assertThat(tags.get(0).path("evidence").asText()).isEqualTo("오피스룩 토트백");
        assertThat(tags.get(1).path("tag").asText()).isEqualTo("방수");
        assertThat(tags.get(1).path("evidence").asText()).isEqualTo("겉: 생활방수 원단");
        assertThat(company.get("/api/products/mine").data()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 아니라고 적은 것과 다른 말의 일부는 권하지 않는다")
    @CsvSource({
        "'천연가죽이 아닙니다', ''",
        "'물세탁 불가, 가벼운 원단', 가벼운",
        "'두껍지 않은 원단', 얇은",
        "'생활방수, 방수 불가', ''",
        "'생활 방수는 안 됩니다', ''",
        "'방수되지 않아요', ''",
        "'방수/발수 불가', ''",
        "'인조가죽 100%', ''",
        "'본체는 방수. 뚜껑은 방수가 아닙니다', ''",
        "'소가죽, 방수 불가', 가죽",
        "'36개월 미만 아기 사용 금지', ''",
        "'어린이, 임산부는 의사와 상의 후 드세요', ''",
        "'손잡이 길이 40cm', ''"
    })
    void doesNotSuggestDenied(String material, String expected) {
        assertThat(names(suggest(Map.of("name", "에코백", "material", material))))
                .isEqualTo(expected.isEmpty() ? List.of() : Arrays.asList(expected.split("\\|")));
    }

    @Test
    @DisplayName("T-121 다른 분야의 태그는 권하지 않는다")
    void onlyTagsOfTheKind() {
        Map<String, Object> drink = new HashMap<>(Map.of("name", "제로슈거 탄산수"));
        assertThat(names(suggest(drink))).isEmpty();

        drink.put("kindId", kind("음료"));
        assertThat(names(suggest(drink))).containsExactly("저칼로리");

        drink.put("kindId", kind("패딩"));
        assertThat(names(suggest(drink))).doesNotContain("저칼로리");
    }

    @Test
    @DisplayName("T-120 이미 단 태그는 빼고 세 개까지 권한다")
    void skipsTagsAlreadyWritten() {
        Map<String, Object> product = new HashMap<>();
        product.put("name", "등산용 방수 초경량 접이식 배낭");
        assertThat(names(suggest(product))).hasSize(TagSuggestionService.MAX_SUGGESTIONS);

        product.put("tags", List.of("트레킹", "생활 방수"));
        assertThat(names(suggest(product))).hasSize(2).contains("접이식").doesNotContain("등산용", "방수");
    }

    @Test
    @DisplayName("T-120 아무것도 적지 않으면 빈 목록이고, 너무 긴 글은 받지 않는다")
    void checksLength() {
        assertThat(suggest(Map.of())).isEmpty();
        Map.of(
                        "name", "가".repeat(101),
                        "material", "가".repeat(501),
                        "sizeGuide", "가".repeat(2001),
                        "tags", Collections.nCopies(11, "태그"))
                .forEach((name, value) ->
                        assertThat(company.post(PATH, Map.of(name, value)).status())
                                .as(name)
                                .isEqualTo(400));
    }

    @Test
    @DisplayName("T-120 기업만 추천을 받는다")
    void onlyCompany() {
        Map<String, Object> product = Map.of("name", "방수 배낭");
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.post(PATH, product).status()).as("%s", role).isEqualTo(403);
        }
        assertThat(Browser.visit(port).post(PATH, product).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-122 어떤 추천기가 근거 없는 사실을 내도 서비스가 버린다")
    void checksEverySuggester() {
        TagSuggester careless =
                product -> List.of(new TagSuggestion("방수", null), new TagSuggestion("출근용", null));
        TagSuggestionService service =
                new TagSuggestionService(List.of(careless), vocabulary, reader);

        assertThat(service.suggest(new ProductText("토트백", null, null, null, null)))
                .containsExactly(new TagSuggestion("출근용", null));
    }

    @Test
    @DisplayName("T-124 글에 쓰임새가 없으면 종류에 어울리는 쓰임새를 짐작한다")
    void guessesUseFromKind() {
        JsonNode tote = suggest(Map.of("name", "클래식 토트백", "kindId", kind("가방")));
        assertThat(names(tote)).containsExactly("데일리", "출근용");
        assertThat(tote.get(0).path("evidence").isNull()).isTrue();

        assertThat(names(suggest(Map.of("name", "등산 배낭", "kindId", kind("가방")))))
                .containsExactly("등산용");
    }

    @Test
    @DisplayName("T-124 글에 적힌 태그를 짐작보다 먼저 권한다")
    void factsComeFirst() {
        Map<String, Object> bag = Map.of("name", "방수 가죽 토트백", "kindId", kind("가방"));
        JsonNode tags = suggest(bag);

        assertThat(names(tags)).containsExactly("방수", "가죽", "데일리");
        assertThat(tags.get(2).path("evidence").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-124 기업이 쓰임새를 이미 달았거나 아니라고 적었으면 짐작하지 않는다")
    void doesNotGuessAgainstCompany() {
        Map<String, Object> bag =
                Map.of("name", "클래식 토트백", "kindId", kind("가방"), "tags", List.of("여행용"));
        assertThat(names(suggest(bag))).isEmpty();

        assertThat(
                        names(
                                suggest(
                                        Map.of(
                                                "name", "클래식 토트백",
                                                "sizeGuide", "출근용 아님",
                                                "kindId", kind("가방")))))
                .containsExactly("데일리");
    }

    @Test
    @DisplayName("T-124 아이나 동물이 쓰는 상품에는 어른의 쓰임새만 빼고 짐작한다")
    void doesNotGuessAdultUseForChild() {
        assertThat(names(suggest(Map.of("name", "유아 원피스", "kindId", kind("원피스")))))
                .containsExactly("아이용");
        assertThat(names(suggest(Map.of("name", "유아 내복", "kindId", kind("내복")))))
                .containsExactly("아이용", "겨울용");
        assertThat(
                        names(
                                suggest(
                                        Map.of(
                                                "name", "클래식 토트백",
                                                "kindId", kind("가방"),
                                                "tags", List.of("키즈")))))
                .containsExactly("데일리");
        assertThat(
                        names(
                                suggest(
                                        Map.of(
                                                "name", "클래식 토트백",
                                                "kindId", kind("가방"),
                                                "tags", List.of("강아지")))))
                .containsExactly("데일리");
    }

    @Test
    @DisplayName("T-124 어디서 쓰는지만 적혀 있으면 언제, 왜 쓰는지는 더 짐작한다")
    void guessesMoreWhenOnlyPlaceIsKnown() {
        assertThat(names(suggest(Map.of("name", "휴대용 선풍기", "kindId", kind("선풍기")))))
                .containsExactly("휴대용", "여름용");
    }

    @Test
    @DisplayName("T-124 다른 데서 쓰는 상품에는 어디서 쓰는지를 짐작하지 않는다")
    void doesNotGuessAnotherPlace() {
        assertThat(names(suggest(Map.of("name", "무선 청소기", "kindId", kind("청소기"))))).contains("가정용");
        assertThat(names(suggest(Map.of("name", "차량용 청소기", "kindId", kind("청소기")))))
                .containsExactly("차량용");
        assertThat(names(suggest(Map.of("name", "식당용 냉장고", "kindId", kind("냉장고")))))
                .containsExactly("업소용");
    }

    @Test
    @DisplayName("T-124 미리 적어 둔 종류와 쓰임새는 모두 실제로 쓰는 말이다")
    void usesKnownWords() {
        Map<String, List<String>> uses = KindTagSuggester.read();

        assertThat(jdbc.sql("SELECT name FROM product_kinds").query(String.class).list())
                .containsAll(uses.keySet());
        assertThat(
                        jdbc.sql("SELECT value FROM search_words WHERE meaning = 'TAG' AND enabled")
                                .query(String.class)
                                .list())
                .containsAll(uses.values().stream().flatMap(List::stream).toList());
        assertThat(uses.values())
                .allSatisfy(some ->
                        assertThat(some).hasSizeBetween(1, 2).allMatch(TagEvidence::mayGuess));
    }

    @Test
    @DisplayName("T-123 이름과 고른 종류가 다르면 이름에서 읽은 종류를 알려 준다")
    void tellsOtherKind() {
        assertThat(kindInName("롱 패딩", "가방")).isEqualTo("패딩");
        assertThat(kindInName("롱 패딩", "패딩")).isNull();
        assertThat(kindInName("인생템", "가방")).isNull();
        assertThat(kindInName("강아지 방한 패딩", "반려동물옷")).isNull();
        assertThat(kindInName("강아지 방한 패딩", "가방")).isNotNull();
        assertThat(company.post(PATH, Map.of("name", "롱 패딩")).data().path("kindInName").isNull())
                .isTrue();
    }

    private String kindInName(String name, String kind) {
        return company.post(PATH, Map.of("name", name, "kindId", kind(kind)))
                .data()
                .path("kindInName")
                .textValue();
    }

    private JsonNode suggest(Map<String, Object> product) {
        Browser.Answer answer = company.post(PATH, product);
        assertThat(answer.status()).isEqualTo(200);
        return answer.data().path("tags");
    }

    private static List<String> names(JsonNode tags) {
        return StreamSupport.stream(tags.spliterator(), false)
                .map(tag -> tag.path("tag").asText())
                .toList();
    }

    private long kind(String name) {
        return jdbc.sql("SELECT id FROM product_kinds WHERE name = :name LIMIT 1")
                .param("name", name)
                .query(Long.class)
                .single();
    }
}
