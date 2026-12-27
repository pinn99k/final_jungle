package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProductClauseTest {

    private static final Set<String> WORDS = Set.of("방수", "생활방수", "가죽", "두껍지않은", "선없는", "노이즈캔슬링");

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 방수가 아니라는 말은 어떻게 적어도 알아본다")
    @ValueSource(
            strings = {
                "생활 방수는 안 됩니다",
                "방수안됨",
                "방수가 되지 않습니다",
                "방수 기능 없음",
                "방수 제품이 아닙니다",
                "방수 처리를 못 하는 원단",
                "방수 불가",
                "방수 미지원",
                "비방수 원단",
                "방수 X",
                "방수(X)",
                "방수: N",
                "방수가 약해요",
                "방수성 낮음",
                "비 오는 날 방수용으로는 피해 주세요",
                "방수, 방풍은 안 됩니다",
                "방수/발수 불가",
                "생활 방수, 방풍 기능 없음",
                "완전 방수, 방풍은 안 됩니다",
                "방수 ❌",
                "방수 X 발수 O",
                "방수 기능을 뺐어요",
                "지원하지 않는 기능: 방수",
                "No 방수",
                "방수, 노이즈캔슬링 없음",
                "방수 원단이라 하기 어렵습니다",
                "방수라고 할 수 없어요"
            })
    void readsDenial(String text) {
        assertThat(denied(text)).contains("방수");
        assertThat(claimed(text)).doesNotContain("방수");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 아니라는 말처럼 생겼어도 좋다는 말은 믿는다")
    @ValueSource(
            strings = {
                "비 걱정 없는 방수 원단",
                "물에 젖지 않는 방수 원단",
                "방수뿐 아니라 방풍까지",
                "편안한 방수 원단",
                "집안 한쪽에 두는 방수 매트",
                "선 없는 방수 이어폰",
                "두껍지 않은 방수 원단",
                "방수, 물세탁 불가",
                "방수, 천연가죽 아님",
                "방수 원단 40 x 30",
                "낮은 방수 의자",
                "양면 방수요",
                "방수 O 발수 X",
                "방수 침낭 X 퀸 사이즈",
                "방수, 변색 없음",
                "방수 원단이라 얼룩이 생기지 않아요",
                "방수. 방풍은 안 됩니다",
                "쾌보주의 방수 앞치마"
            })
    void readsClaim(String text) {
        assertThat(claimed(text)).contains("방수");
        assertThat(denied(text)).doesNotContain("방수");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 가죽을 흉내 낸 소재는 가죽이 아니다")
    @ValueSource(
            strings = {
                "인조가죽",
                "합성 가죽 100%",
                "에코 레더",
                "PU 가죽",
                "가죽 느낌의 폴리우레탄",
                "가죽처럼 보이는 원단",
                "가죽 0%",
                "인조 양가죽",
                "레자 가죽",
                "신세틱 레더",
                "가죽(PU)",
                "가죽(인조)",
                "가죽이라 할 수 없습니다",
                "가죽이라 보기 어려워요"
            })
    void readsImitation(String text) {
        assertThat(claimed(text)).doesNotContain("가죽", "레더");
        assertThat(denied(text)).containsAnyOf("가죽", "레더");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 소재는 하나씩 읽는다")
    @CsvSource({
        "'겉감 소가죽, 안감 합성 가죽', 소가죽",
        "'소가죽, 방수 불가', 소가죽",
        "'소가죽, 합성고무 밑창', 소가죽",
        "'양면 캐시미어 울코트', 캐시미어",
        "'면 80% 울 0%', 면",
        "'면 프린트 티셔츠', 면"
    })
    void readsEachMaterial(String text, String claimed) {
        assertThat(claimed(text)).contains(claimed);
        assertThat(denied(text)).doesNotContain(claimed);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 부탁하거나 말리는 글은 근거로 삼지 않는다")
    @ValueSource(strings = {"방수 스프레이를 따로 뿌려 주세요", "겨울에는 추워요"})
    void skipsAdvice(String text) {
        assertThat(claimed(text)).isBlank();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-121 겉면을 말하는 '면'은 소재가 아니다")
    @ValueSource(strings = {"한 면만 코팅했어요", "양면 테이프", "한쪽 면 프린트"})
    void skipsSurface(String text) {
        assertThat(claimed(text)).doesNotContain("면 ", "양면", "면만");
    }

    private static String claimed(String text) {
        return split(text).stream().map(ProductClause::claimed).collect(Collectors.joining("|"));
    }

    private static String denied(String text) {
        return split(text).stream().map(ProductClause::denied).collect(Collectors.joining("|"));
    }

    private static List<ProductClause> split(String text) {
        return ProductClause.split(text, WORDS);
    }
}
