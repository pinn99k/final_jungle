package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TagEvidenceTest {

    private static final ProductText PRODUCT =
            new ProductText("유아 토트백", "겉감 소가죽 100%, 안감 면", "강아지 그림", null, null);

    @Test
    @DisplayName("T-122 사실은 근거가 글에 있을 때만 권한다")
    void factNeedsEvidence() {
        assertThat(allows("가죽", "겉감 소가죽 100%")).isTrue();
        for (String evidence : new String[] {null, "", " ", "방수 원단"}) {
            assertThat(allows("방수", evidence)).as("근거 %s", evidence).isFalse();
        }
    }

    @Test
    @DisplayName("T-122 쓰임새는 근거 없이 짐작해도 되지만, 아이와 강아지에게 쓴다고는 짐작하지 않는다")
    void useMayBeGuessed() {
        assertThat(allows("출근용", null)).isTrue();
        assertThat(allows("아이용", null)).isFalse();
        assertThat(allows("강아지용", null)).isFalse();
    }

    @Test
    @DisplayName("T-122 아이와 동물에게 쓴다는 태그는 이름에 적혀 있을 때만 권한다")
    void riskyTagsComeFromName() {
        assertThat(allows("아이용", "유아 토트백")).isTrue();
        assertThat(allows("강아지용", "강아지 그림")).isFalse();
    }

    @Test
    @DisplayName("T-122 칸과 칸을 이어 붙여야 나오는 말은 근거가 아니다")
    void doesNotJoinFields() {
        assertThat(allows("가죽", "토트백 겉감")).isFalse();
    }

    private static boolean allows(String tag, String evidence) {
        return TagEvidence.allows(new TagSuggestion(tag, evidence), PRODUCT);
    }
}
