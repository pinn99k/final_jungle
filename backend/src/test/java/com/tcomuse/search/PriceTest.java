package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceTest {

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-64 가격을 숫자와 한글로 알아듣는다")
    @CsvSource(
            nullValues = "-",
            value = {
                "5만원 이하, -, 50000",
                "5만원 미만, -, 49999",
                "5만원 초과, 50001, -",
                "3만원~5만원 미만, 30000, 49999",
                "십만원이하, -, 100000",
                "3만5천원까지, -, 35000",
                "7만원 안 넘는, -, 70000",
                "7만원도 안 넘는, -, 70000",
                "10만원 안 되는, -, 99999",
                "10만원도 안되는, -, 99999",
                "10만원 이상은 안 되는, -, 99999",
                "10만원 이상 안 되는, -, 99999",
                "10만원 넘는거 안 되는, -, 100000",
                "10만원 넘는 것은 안 되는, -, 100000",
                "10만원 이상 말고, -, 99999",
                "10만원 이상인 건 빼고, -, 99999",
                "10만원 이하 말고, 100001, -",
                "10만원 이상 제외, -, 99999",
                "10만원 이상이면 안 되는, -, 99999",
                "10만원 이상짜리는 안 되는, -, 99999",
                "10만원 넘으면 안 되는, -, 100000",
                "3만원 이하 은 말고 금 목걸이, -, 30000",
                "3만원 이하 은 빼고 목걸이, -, 30000",
                "10만원 이상 되는, 100000, -",
                "5만원대 말고, -, -",
                "10만원 넘지 않는, -, 100000",
                "30000원 이상, 30000, -",
                "이십오만원 넘는, 250001, -",
                "5만원이 넘는, 50001, -",
                "5만원을 넘는, 50001, -",
                "5만원이 넘으면 좋은, 50001, -",
                "5만원을 넘지 않는, -, 50000",
                "5만원을 넘지 않으면 좋은, -, 50000",
                "5만원을 안 넘는, -, 50000",
                "5만원을 안 넘으면 좋은, -, 50000",
                "5만원 아래, -, 49999",
                "5만원 밑으로, -, 49999",
                "5만원 아래 말고, 50000, -",
                "5만원 넘버링 티셔츠, 40000, 60000",
                "5만원대, 50000, 59999",
                "10만원대, 100000, 199999",
                "만원 이하, -, 10000",
                "5천원 이하, -, 5000",
                "3만원에서 5만원, 30000, 50000",
                "5만원, 40000, 60000",
                "5만원 10만원, 50000, 100000",
                "10만원 대형 가방, 80000, 120000",
                "10만원대형가방, 80000, 120000",
                "3만원 대용량 텀블러, 24000, 36000",
                "3만원대로 텀블러, 30000, 39999",
                "3만원대텀블러, 30000, 39999",
                "3만원대접시, 30000, 39999",
                "5만 원피스, 40000, 60000",
                "5만원피스, 40000, 60000",
                "3만 원목 의자, 24000, 36000",
                "5만원 10만원대, 50000, 199999",
                "3만원목도리, 24000, 36000",
                "3만원 밑반찬, 24000, 36000",
                "만원하는 양말, 8000, 12000",
                "가방만원이하, -, 10000",
                "999999999원 이하, -, 999999999",
                "99999만원 이하, -, 999990000"
            })
    void reads(String text, Integer min, Integer max) {
        assertThat(Price.takeFrom(text).price()).isEqualTo(new Price(min, max));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-1 가격 뒤에서 싫다고 하면 반대쪽 가격을 찾는다")
    @CsvSource(
            nullValues = "-",
            value = {
                "10만원 이상은 안 돼요 가방, -, 99999",
                "10만원 이상이 아닌 가방, -, 99999",
                "10만원 이상은 싫어 가방, -, 99999",
                "10만원 이상 싫은데 가방, -, 99999",
                "10만원 이상은 별로예요 가방, -, 99999",
                "10만원 이상은 빼주세요 가방, -, 99999",
                "10만원 이상은 보여주지 마세요 가방, -, 99999",
                "10만원 이상만 아니면 돼 가방, -, 99999",
                "10만원 이상은 부담돼요 가방, -, 99999",
                "10만원 넘으면 비싸요 가방, -, 100000",
                "10만원 넘는 건 싫어요 가방, -, 100000",
                "10만원 넘지 말고 가방, -, 100000",
                "10만원 넘는 거 다 빼고 가방, -, 100000",
                "10만원 안 넘었으면 가방, -, 100000",
                "10만원 이하는 싫어 가방, 100001, -",
                "10만원 이상도 부담 없는 가방, 100000, -",
                "10만원 이상도 부담스럽지 않은 가방, 100000, -",
                "10만원 이상도 부담이 적은 가방, 100000, -",
                "10만원 이상 비싸 보이는 가방, 100000, -",
                "10만원 이상 비싸도 되는 가방, 100000, -",
                "10만원 이상 비싸고 좋은 가방, 100000, -",
                "10만원 좀 안 되는 가방, 80000, 120000",
                "10만원 이상은 부담스러워요 가방, -, 99999",
                "10만원은 너무 비싸요 가방, -, 99999",
                "10만원 이상은 좀 싫어요 가방, -, 99999",
                "10만원 이상 아니면 돼요 가방, -, 99999",
                "10만원 이하는 별로 없나요 가방, -, 100000",
                "10만원 이하인 거 없는지 가방, -, 100000",
                "10만원 넘는 게 싫어 가방, -, 100000",
                "5만원 이하 없으면 10만원 이하 가방, -, 100000",
                "5만원 이하로 안 되면 10만원 이하 가방, -, 100000"
            })
    void readsDislike(String text, Integer min, Integer max) {
        Price.Found found = Price.takeFrom(text);

        assertThat(found.price()).isEqualTo(new Price(min, max));
        assertThat(found.not()).isEqualTo(Price.ANY);
        assertThat(found.rest()).endsWith("가방");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-2 가격 하나나 가격대를 빼 달라고 하면 그 가격대만 뺀다")
    @CsvSource(
            nullValues = "-",
            value = {
                "5만원대 말고 가방, 50000, 59999, -, -",
                "10만원대는 싫어요 가방, 100000, 199999, -, -",
                "5만원 말고 가방, 40000, 60000, -, -",
                "5만원짜리는 빼고 가방, 40000, 60000, -, -",
                "5만원 말고 10만원 가방, 50000, 50000, 80000, 120000",
                "5만원 말고 6만원 가방, 50000, 50000, 48000, 72000",
                "5만원 말고 4만원대 가방, 50000, 50000, 40000, 49999",
                "5만원 말고 5만원 이하 가방, 50000, 50000, -, 50000",
                "20만원 이하인데 5만원에서 10만원 말고 가방, 50000, 100000, -, 200000",
                "10만원 이하인데 5만원대 말고 가방, 50000, 59999, -, 100000",
                "5만원~10만원 말고 가방, 50000, 100000, -, -",
                "5~10만원 말고 가방, 50000, 100000, -, -",
                "5만원에서 10만원대는 싫어 가방, 50000, 199999, -, -",
                "5만원 가방 10만원은 싫어, 100000, 100000, 40000, 60000"
            })
    void excludesPriceBand(String text, int notMin, int notMax, Integer min, Integer max) {
        Understood read = SentenceParser.parse(text, words -> List.of());

        assertThat(read.not().price()).isEqualTo(new Price(notMin, notMax));
        assertThat(read.price()).isEqualTo(new Price(min, max));
        assertThat(read.unknown()).containsExactly("가방");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-4 가격 뒤에서 아니라는 말을 두 번 하면 그 가격을 찾고, 세 번 하면 뺀다")
    @CsvSource(
            nullValues = "-",
            value = {
                "10만원 이하 아니면 싫어 가방, -, 100000",
                "10만원 이하가 아니면 안 돼요 가방, -, 100000",
                "10만원 이하 말고는 싫어 가방, -, 100000",
                "10만원 이상 아닌 거 말고 가방, 100000, -",
                "10만원 이상 안 되는 거 말고는 싫어 가방, -, 99999",
                "10만원 이상 아닌 거 아니면 안 돼요 가방, -, 99999"
            })
    void readsDoubleNegation(String text, Integer min, Integer max) {
        Price.Found found = Price.takeFrom(text);

        assertThat(found.price()).isEqualTo(new Price(min, max));
        assertThat(found.rest().strip()).isEqualTo("가방");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-64 가격을 뗀 자리에 찾는 말이 잘리지 않고 남는다")
    @CsvSource({
        "10만원 대형 가방, 대형 가방",
        "3만원 대용량 텀블러, 대용량 텀블러",
        "5만 원피스, 원피스",
        "5만원피스, 원피스",
        "3만 원목 의자, 원목 의자",
        "3만원 밑반찬, 밑반찬",
        "10만원 말고 가방, 가방",
        "10만원 이하 검은색 말고, 검은색 말고",
        "3만원대접시, 접시"
    })
    void keepsWords(String text, String rest) {
        assertThat(Price.takeFrom(text).rest().strip()).isEqualTo(rest);
    }

    @Test
    @DisplayName("T-64 물결표로 적은 가격의 범위를 알아듣는다")
    void readsRange() {
        for (String text : List.of("5만원~10만원 가방", "5~10만원 가방", "5만 ~ 10만원 가방", "5-10만원 가방")) {
            Understood read = SentenceParser.parse(text, words -> List.of());
            assertThat(read.price()).as(text).isEqualTo(new Price(50_000, 100_000));
        }
        for (String text :
                List.of(
                        "5만원~10만원 이하 가방",
                        "5~10만원 이하 가방",
                        "5만원~10만원까지 가방",
                        "50000~100000원 가방",
                        "50,000~100,000원 가방",
                        "50,000 - 100,000원 이하 가방",
                        "50,000원~100,000원 가방")) {
            Understood read = SentenceParser.parse(text, words -> List.of());
            assertThat(read.price()).as(text).isEqualTo(new Price(50_000, 100_000));
            assertThat(read.unknown()).as(text).containsExactly("가방");
        }
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-64 단위를 섞거나 한쪽에만 적은 범위도 알아듣는다")
    @CsvSource({
        "5000~1만원 가방, 5000, 10000",
        "5천~1만원 가방, 5000, 10000",
        "3천~5천원 가방, 3000, 5000",
        "3~5천원 가방, 3000, 5000",
        "1.5~2만원 가방, 15000, 20000",
        "가방5000~10000원, 5000, 10000",
        "가방5~10만원, 50000, 100000",
        "5~10만원대 가방, 50000, 199999"
    })
    void readsMixedRange(String text, int min, int max) {
        Understood read = SentenceParser.parse(text, words -> List.of());

        assertThat(read.price()).isEqualTo(new Price(min, max));
        assertThat(read.unknown()).containsExactly("가방");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-64 모델 이름과 전화번호를 가격의 범위로 읽지 않는다")
    @CsvSource(
            nullValues = "-",
            value = {
                "100-200 원피스, -, -, 100-200 원피스",
                "100-200원피스, -, -, 100-200원피스",
                "500~1000 원두, -, -, 500~1000 원두",
                "100-200 원목 의자, -, -, 100-200 원목 의자",
                "010-1234-5678 원피스, -, -, 010-1234-5678 원피스",
                "K200-50000원 키보드, 40000, 60000, K200- 키보드",
                "RTX4090-2000000원 그래픽카드, 1600000, 2400000, RTX4090- 그래픽카드",
                "K2-5만원 키보드, 40000, 60000, K2- 키보드",
                "2-3인용 30000원 텐트, 24000, 36000, 2-3인용 텐트"
            })
    void doesNotReadAsRange(String text, Integer min, Integer max, String rest) {
        Price.Found found = Price.takeFrom(Price.spellOutRange(text));

        assertThat(found.price()).isEqualTo(new Price(min, max));
        assertThat(found.rest().replaceAll("\\s+", " ")).isEqualTo(rest);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-353-7 가격을 이어 말할 때 한쪽 끝만 말하면 다른 끝은 남기고, 범위가 뒤집히거나 양 끝을 말하면 나중 것을 따른다")
    @CsvSource(
            nullValues = "-",
            value = {
                "5만원 이하 | 3만원 이상 | 6만원 이하, 30000, 60000",
                "3만원 이상 | 6만원 이하 | 2만원 이상, 20000, 60000",
                "3만원 이상 | 6만원 이하 | 2만원 이하, -, 20000",
                "3만원 이상 | 6만원 이하 | 7만원 이상, 70000, -",
                "3만원 이상 | 6만원 이하 | 4만원대, 40000, 49999",
                "5만원대 | 10만원 이하, 50000, 100000"
            })
    void combinesSequentially(String steps, Integer min, Integer max) {
        Price combined = Price.ANY;
        for (String step : steps.split("\\|")) {
            combined = combined.and(Price.takeFrom(step.strip()).price());
        }
        assertThat(combined).isEqualTo(new Price(min, max));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-64 가격이 아닌 숫자와 말은 건드리지 않는다")
    @CsvSource({
        "만두",
        "2인용 소파",
        "15인치 노트북",
        "신발 270",
        "천 가방",
        "가디건만 보여줘",
        "가방만 원해요",
        "가방만원해요",
        "가방만 원피스"
    })
    void leaves(String text) {
        Price.Found found = Price.takeFrom(text);

        assertThat(found.price()).isEqualTo(Price.ANY);
        assertThat(found.rest()).isEqualTo(text);
    }
}
