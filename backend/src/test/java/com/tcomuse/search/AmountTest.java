package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.search.Amount.Edge;
import com.tcomuse.search.Amount.Found;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AmountTest {

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-277-3 T-215-1 T-215-4 무게와 부피를 작은 단위로 맞춰 알아듣는다")
    @CsvSource(
            nullValues = "-",
            value = {
                "500g 딸기, g, 500, 500, 딸기",
                "딸기 500 그램, g, 500, 500, 딸기",
                "0.5kg 딸기, g, 500, 500, 딸기",
                "1키로 이하 텐트, g, -, 1000, 텐트",
                "1kg 미만 텐트, g, -, 1000 빼고, 텐트",
                "1kg 안 되는 텐트, g, -, 1000 빼고, 텐트",
                "1kg 안 넘는 텐트, g, -, 1000, 텐트",
                "1kg을 안 넘는 텐트, g, -, 1000, 텐트",
                "1kg이 넘는 텐트, g, 1000 빼고, -, 텐트",
                "1kg 아래 텐트, g, -, 1000 빼고, 텐트",
                "1kg 넘는 거 말고 텐트, g, -, 1000, 텐트",
                "1kg 이상 말고 텐트, g, -, 1000 빼고, 텐트",
                "1kg 이상은 싫어 텐트, g, -, 1000 빼고, 텐트",
                "1kg 이상이 아닌 텐트, g, -, 1000 빼고, 텐트",
                "1kg 이하 아니면 안 되는 텐트, g, -, 1000, 텐트",
                "2킬로그램 이상 아령, g, 2000, -, 아령",
                "500ml 텀블러, ml, 500, 500, 텀블러",
                "1.5l 이하 텀블러, ml, -, 1500, 텀블러",
                "1리터 넘는 텀블러, ml, 1000 빼고, -, 텀블러",
                "1리터 초과 텀블러, ml, 1000 빼고, -, 텀블러",
                "1리터 미만 말고 텀블러, ml, 1000, -, 텀블러",
                "500g 초과 1kg 미만 딸기, g, 500 빼고, 1000 빼고, 딸기",
                "500g 이상 1kg 이하 딸기, g, 500, 1000, 딸기",
                "3g 이하 반지, g, -, 3, 반지"
            })
    void understands(String sentence, String unit, String min, String max, String rest) {
        Found found = Amount.takeFrom(sentence);

        assertThat(found.amount().unit()).isEqualTo(unit);
        assertThat(found.amount().min()).isEqualTo(edge(min));
        assertThat(found.amount().max()).isEqualTo(edge(max));
        assertThat(found.rest().strip()).isEqualTo(rest);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-277-3 무게나 부피가 아닌 말은 건드리지 않는다")
    @ValueSource(
            strings = {
                "2xl 패딩",
                "5g 스마트폰",
                "k200g 키보드",
                "아이폰 15 gb",
                "3단 우산",
                "l 레깅스",
                "128기가 usb",
                "1000000000g",
                "500g 싫어요 원두"
            })
    void leavesOthers(String sentence) {
        Found found = Amount.takeFrom(sentence);

        assertThat(found.amount()).isNull();
        assertThat(found.rest()).isEqualTo(sentence);
    }

    private static Edge edge(String written) {
        if (written == null) {
            return null;
        }
        return new Edge(new BigDecimal(written.replace(" 빼고", "")), !written.endsWith("빼고"));
    }
}
