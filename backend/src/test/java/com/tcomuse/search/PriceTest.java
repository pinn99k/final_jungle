package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceTest {

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-61 가격을 숫자와 한글로 알아듣는다")
    @CsvSource(
            nullValues = "-",
            value = {
                "5만원 이하, -, 50000",
                "십만원이하, -, 100000",
                "3만5천원까지, -, 35000",
                "7만원 안 넘는, -, 70000",
                "10만원 넘지 않는, -, 100000",
                "30000원 이상, 30000, -",
                "이십오만원 넘는, 250000, -",
                "5만원대, 50000, 59999",
                "10만원대, 100000, 199999",
                "만원 이하, -, 10000",
                "5천원 이하, -, 5000",
                "3만원에서 5만원, 30000, 50000",
                "5만원, 40000, 60000",
                "999999999원 이하, -, 999999999",
                "99999만원 이하, -, 999990000"
            })
    void reads(String text, Integer min, Integer max) {
        assertThat(Price.takeFrom(text).price()).isEqualTo(new Price(min, max));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-61 가격이 아닌 숫자와 말은 건드리지 않는다")
    @CsvSource({"만두", "2인용 소파", "15인치 노트북", "신발 270", "천 가방", "가디건만 보여줘"})
    void leaves(String text) {
        Price.Found found = Price.takeFrom(text);

        assertThat(found.price()).isEqualTo(Price.ANY);
        assertThat(found.rest()).isEqualTo(text);
    }
}
