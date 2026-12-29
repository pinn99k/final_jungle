package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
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
        Map<String, Object> drink = new HashMap<>(Map.of("name", "저칼로리 탄산수"));
        assertThat(names(suggest(drink))).isEmpty();

        drink.put("kindId", kind("음료"));
        assertThat(names(suggest(drink))).containsExactly("저칼로리");

        drink.put("kindId", kind("패딩"));
        assertThat(names(suggest(drink))).doesNotContain("저칼로리");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-276-1 법으로 기준이 있는 말은 글에 그 말이 그대로 있을 때만 권한다")
    @CsvSource({
        "크림, 화이트닝 크림, ''",
        "크림, 미백 크림, 미백",
        "음료, 제로슈거 탄산수, ''",
        "캔들, 벌레퇴치 캔들, ''",
        "비타민, 면역 비타민, ''",
        "크림, 주름 개선 크림, 주름개선"
    })
    void suggestsRegulatedTagOnlyWhenWritten(String kind, String name, String expected) {
        assertThat(names(suggest(Map.of("name", name, "kindId", kind(kind)))))
                .isEqualTo(expected.isEmpty() ? List.of() : List.of(expected));
    }

    @Test
    @DisplayName("T-120 이미 단 태그는 빼고 세 개까지 권한다")
    void skipsTagsAlreadyWritten() {
        Map<String, Object> product = new HashMap<>();
        product.put("name", "등산용 방수 초경량 접이식 배낭");
        assertThat(names(suggest(product))).hasSize(TagSuggestionService.MAX_FROM_TEXT);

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
    @DisplayName("T-122 아이와 동물에게 쓴다는 태그는 이름에 적혀 있을 때만 읽는다")
    void readsRiskyTagsOnlyFromName() {
        assertThat(names(suggest(Map.of("name", "유아 토트백")))).containsExactly("아이용");
        assertThat(names(suggest(Map.of("name", "토트백", "material", "유아 그림")))).isEmpty();
    }

    @Test
    @DisplayName("T-124 글에 없는 쓰임새는 글에서 읽은 태그로 권하지 않는다")
    void suggestsOnlyWhatIsWritten() {
        assertThat(suggest(Map.of("name", "클래식 토트백", "kindId", kind("가방")))).isEmpty();
    }

    @Test
    @DisplayName("T-276-1 같은 종류에 많이 단 태그를 쓰는 기업이 많은 것부터 권한다")
    void popularTagsOfTheKind() {
        // 앞의 셋은 같은 뜻이라 하나로 센다. 한 기업이 여러 번 단 '방수'는 두 기업이 단 '튼튼한' 뒤다.
        fixtures.searchable("캠핑의자", null, 1_000, 1, "차박", "튼튼한");
        fixtures.searchable("캠핑의자", null, 1_000, 1, "캠핑", "견고한");
        long oneCompany = fixtures.searchable("캠핑의자", null, 1_000, 1, "캠핑용", "방수").companyId();
        for (int more = 0; more < 3; more++) {
            ownedBy(oneCompany, fixtures.searchable("캠핑의자", null, 1_000, 1, "방수"));
        }
        // 사전에 없는 말과 다른 분야의 말, 다른 종류의 태그는 권하지 않는다.
        fixtures.searchable("캠핑의자", null, 1_000, 1, "우리회사짱", "매운");
        fixtures.searchable("유모차", null, 1_000, 1, "선물용");

        assertThat(popular("캠핑의자")).startsWith("캠핑용", "튼튼한", "방수").doesNotContain("선물용", "매운");
        assertThat(popular("캠핑의자")).doesNotContain("우리회사짱", "차박", "견고한").doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("T-276-1 올라온 상품이 없는 종류에는 미리 적어 둔 태그를, 많으면 열 개까지만 권한다")
    void popularTagsWhenFewOrMany() {
        assertThat(popular("담요")).startsWith("겨울용", "면", "따뜻한").hasSize(6);

        fixtures.searchable(
                "담요", null, 1_000, 1, "가벼운", "두꺼운", "따뜻한", "부드러운", "편한", "여성용", "남성용", "데일리");
        fixtures.searchable("담요", null, 1_000, 1, "선물용", "울", "커플");
        assertThat(popular("담요")).hasSize(TagSuggestionService.MAX_POPULAR).doesNotContain("캠핑용");
    }

    @Test
    @DisplayName("T-276-1 태그의 이름을 끄면 같은 뜻의 말을 단 상품이 있어도, 미리 적어 두었어도 권하지 않는다")
    void neverSuggestsDisabledName() {
        fixtures.searchable("러그", null, 1_000, 1, "포근한");
        jdbc.sql("UPDATE search_words SET enabled = FALSE WHERE word IN ('따뜻한', '사무용')").update();
        try {
            assertThat(popular("러그")).contains("대형").doesNotContain("따뜻한", "사무용");
        } finally {
            jdbc.sql("UPDATE search_words SET enabled = TRUE WHERE word IN ('따뜻한', '사무용')")
                    .update();
        }
    }

    @Test
    @DisplayName("T-276-1 많이 단 태그의 이름을 여럿 꺼도 그다음으로 많이 단 태그로 열 개를 채운다")
    void fillsAfterDisabledNames() {
        for (int company = 0; company < 2; company++) {
            fixtures.searchable("전기장판", null, 1_000, 1, "소가죽", "견고한", "포근한");
        }
        List<String> used =
                List.of("가벼운", "두꺼운", "부드러운", "편한", "여성용", "남성용", "데일리", "선물용", "커플", "대형");
        fixtures.searchable("전기장판", null, 1_000, 1, used.toArray(String[]::new));
        jdbc.sql("UPDATE search_words SET enabled = FALSE WHERE word IN ('가죽', '튼튼한', '따뜻한')")
                .update();
        try {
            assertThat(popular("전기장판")).containsExactlyInAnyOrderElementsOf(used);
        } finally {
            jdbc.sql("UPDATE search_words SET enabled = TRUE WHERE word IN ('가죽', '튼튼한', '따뜻한')")
                    .update();
        }
    }

    @Test
    @DisplayName("T-276-1 인증이나 기준을 맞춰야 쓰는 말은 여러 기업이 달았어도 권하지 않고 열 개를 채운다")
    void neverSuggestsCertifiedTag() {
        for (int i = 0; i < 3; i++) {
            fixtures.searchable("쌀", null, 1_000, 1, "유기농", "친환경", "저칼로리");
        }
        assertThat(popular("쌀")).doesNotContain("유기농", "친환경", "저칼로리").contains("대용량");
        for (int i = 0; i < 3; i++) {
            fixtures.searchable("홍삼", null, 1_000, 1, "면역", "하루한번");
        }
        assertThat(popular("홍삼")).doesNotContain("면역력").contains("하루한번");
        assertThat(TagSuggestionService.readStarters().values())
                .allSatisfy(tags -> assertThat(tags).doesNotContain("유기농", "무농약", "친환경", "저칼로리"));
    }

    @Test
    @DisplayName("T-276-1 쓰는 기업 수가 같으면 단 상품이 많은 태그가 먼저다")
    void moreProductsFirst() {
        long company = fixtures.searchable("라켓", null, 1_000, 1, "튼튼한", "가벼운").companyId();
        ownedBy(company, fixtures.searchable("라켓", null, 1_000, 1, "튼튼한"));

        assertThat(popular("라켓")).startsWith("튼튼한", "가벼운");
    }

    @Test
    @DisplayName("T-276-1 최근 상품 2,000개만 센다")
    void countsRecentProductsOnly() {
        long company = fixtures.searchable("낚싯대", null, 1_000, 1, "커플").companyId();
        jdbc.sql(
                        """
                        INSERT INTO products (company_id, name, image_url, price, created_at, kind_id, tags)
                        SELECT :company, '낚싯대 ' || n, '/x', 1000, now(), :kind, '{튼튼한}' FROM generate_series(1, 2000) n
                        """)
                .param("company", company)
                .param("kind", kind("낚싯대"))
                .update();

        assertThat(popular("낚싯대")).startsWith("튼튼한").doesNotContain("커플");
    }

    @Test
    @DisplayName("T-276-1 끈 태그는 권하지 않지만, 문장에서 나눠 읽으려고 꺼 둔 '부모님선물'은 권한다")
    void popularTagsWithoutDisabled() {
        fixtures.searchable("찜질기", null, 1_000, 1, "부모님선물", "저소음");
        jdbc.sql("UPDATE search_words SET enabled = FALSE WHERE word = '저소음'").update();
        try {
            assertThat(popular("찜질기")).contains("부모님선물").doesNotContain("저소음");
        } finally {
            jdbc.sql("UPDATE search_words SET enabled = TRUE WHERE word = '저소음'").update();
        }
    }

    @Test
    @DisplayName("T-276-1 기업만 많이 다는 태그를 보고, 종류를 보내지 않으면 400이다")
    void onlyCompanySeesPopularTags() {
        String path = "/api/products/popular-tags";
        assertThat(company.get(path).status()).isEqualTo(400);
        assertThat(company.get(path + "?kindId=0").data()).isEmpty();
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.get(path + "?kindId=1").status()).as("%s", role).isEqualTo(403);
        }
        assertThat(Browser.visit(port).get(path + "?kindId=1").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-276-1 미리 적어 둔 종류와 태그는 모두 실제로 쓰는 말이다")
    void startersAreKnownWords() {
        Map<String, List<String>> starters = TagSuggestionService.readStarters();

        assertThat(jdbc.sql("SELECT name FROM product_kinds").query(String.class).list())
                .containsAll(starters.keySet());
        assertThat(
                        jdbc.sql("SELECT value FROM search_words WHERE meaning = 'TAG' AND enabled")
                                .query(String.class)
                                .list())
                .containsAll(starters.values().stream().flatMap(List::stream).toList());
        assertThat(starters.values())
                .allSatisfy(some ->
                        assertThat(some)
                                .doesNotHaveDuplicates()
                                .hasSizeBetween(1, TagSuggestionService.MAX_POPULAR));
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

    private List<String> popular(String kind) {
        Browser.Answer answer = company.get("/api/products/popular-tags?kindId=" + kind(kind));
        assertThat(answer.status()).isEqualTo(200);
        return StreamSupport.stream(answer.data().spliterator(), false)
                .map(JsonNode::asText)
                .toList();
    }

    private void ownedBy(long companyId, Fixtures.Product product) {
        jdbc.sql("UPDATE products SET company_id = :company WHERE id = :id")
                .param("company", companyId)
                .param("id", product.id())
                .update();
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
