package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProfanityFilterTest {

    private final ProfanityFilter filter = new ProfanityFilter();

    @ParameterizedTest(name = "T-41 막는다: {0}")
    @ValueSource(
            strings = {
                "시발",
                "아 시발 뭐야",
                "시발ㅋㅋㅋ",
                "ㅋㅋㅋㅋ시발",
                "안녕!시발",
                "시 발",
                "야 시 발",
                "시1발",
                "시.발놈아",
                "시~~발",
                "시\u200B발",
                "ㅅㅂ",
                "ㅅ ㅂ 진짜",
                "이런병신같은",
                "병1신",
                "개 새 끼",
                "개새끼들",
                "존나 비싸네",
                "FUCK you",
                "tlqkf"
            })
    void blocks(String text) {
        assertThat(filter.matches(text)).isTrue();
    }

    @ParameterizedTest(name = "T-42 막지 않는다: {0}")
    @ValueSource(
            strings = {
                "혹시 발송 언제 돼요?",
                "혹시발송되나요",
                "다시 발라 봐 주세요",
                "다시발라주세요",
                "역시 발색 좋네요",
                "3시 발송되나요",
                "3시발송되나요",
                "3시.발송 맞죠?",
                "3시 발 사이즈 재 볼게요",
                "여기가 유행의 시발점이네요",
                "아저씨발 사이즈도 있어요?",
                "솜씨발휘 하셨네",
                "새끼손가락에 맞는 반지 있나요",
                "새끼 고양이도 써도 돼요?",
                "너무 자세히 보지 마세요",
                "시바견 인형 귀여워요",
                "미친 가격이네요",
                "씹는 맛이 좋아요",
                "세탁기 돌려도 돼요?",
                "ㅋㅋㅋㅋㅋ",
                "👍👍",
                "100",
                "18000원 맞아요?"
            })
    void allows(String text) {
        assertThat(filter.matches(text)).isFalse();
    }
}
