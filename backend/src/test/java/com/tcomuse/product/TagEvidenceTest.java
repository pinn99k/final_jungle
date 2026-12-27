package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TagEvidenceTest {

    private static final List<String> WRITTEN = List.of("클래식 토트백", "겉감 소가죽 100%, 안감 면");

    @Test
    @DisplayName("T-122 근거가 글에 있으면 띄어쓰기가 달라도 그대로 권한다")
    void keepsEvidence() {
        TagSuggestion leather = new TagSuggestion("가죽", "겉감소가죽");

        assertThat(TagEvidence.check(leather, WRITTEN)).contains(leather);
    }

    @Test
    @DisplayName("T-122 사실은 근거가 없거나 지어냈으면 권하지 않는다")
    void dropsFactWithoutEvidence() {
        for (String evidence : new String[] {null, "", "%", "방수 원단"}) {
            assertThat(TagEvidence.check(new TagSuggestion("방수", evidence), WRITTEN))
                    .as("근거 %s", evidence)
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("T-122 쓰임새는 근거가 없거나 지어냈으면 짐작으로 권한다")
    void turnsUseIntoGuess() {
        for (String evidence : new String[] {null, "출근할 때 좋은"}) {
            assertThat(TagEvidence.check(new TagSuggestion("출근용", evidence), WRITTEN))
                    .contains(new TagSuggestion("출근용", null));
        }
    }

    @Test
    @DisplayName("T-122 칸과 칸을 이어 붙여야 나오는 말은 근거가 아니다")
    void doesNotJoinFields() {
        assertThat(TagEvidence.check(new TagSuggestion("가죽", "토트백 겉감"), WRITTEN)).isEmpty();
    }
}
