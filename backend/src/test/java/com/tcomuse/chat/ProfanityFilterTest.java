package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProfanityFilterTest {

    private final ProfanityFilter filter = new ProfanityFilter();

    @ParameterizedTest(name = "T-44 막는다: {0}")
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
                "tlqkf",
                "야이 또라이야",
                "뒤져라 진짜",
                "느그애미",
                "호로새끼네",
                "짱깨 물건이네",
                "섹스",
                "뻐큐",
                "Tlval",
                "qudtls이네",
                "Byeongsin a",
                "아 shibal",
                "존na 비싸네",
                "ㅂㅕㅇ신 같네",
                "ㅆ ㅣ 발",
                "ㅅ발 뭐야",
                "아 시ㅂ",
                "ㅁㅊ놈이네",
                "갮볎싮잆넶",
                "개새/끼들아",
                "미친.놈이",
                "ㅅ1발",
                "개/머저리노",
                "아니/개새/끼야",
                "개새",
                "개새ㅋㅋ",
                "개새야",
                "개새들아",
                "개새연",
                "개새년",
                "개 새 년",
                "개새 같은 년",
                "붕신",
                "붕ㅅ 같네",
                "쉬벗",
                "나가뒤져라",
                "나가뒤져",
                "나가 죽어라",
                "안뒈져서 아쉽네",
                "ㅗ",
                "쇼호스트 ㅗ",
                "ㅡㅡㅗ",
                "ㅗㅠㅠ",
                "ㅋㅋ개새",
                "!!개새",
                "이 ㄱㅅ기다",
                "미친 년",
                "저 미친 놈들 봐"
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
                "18000원 맞아요?",
                "저녁8시발송 맞나요",
                "보지도 않고 샀어요",
                "가방 뒤져 봤어요",
                "바지가 자지러지게 편해요",
                "돌아이 선물로 좋아요?",
                "등신대 받을 수 있나요",
                "유니섹스 맞아요?",
                "브랄렛 있어요?",
                "몇 조까지 있어요?",
                "건강간식 추천해 주세요",
                "휴지롤 몇 개예요?",
                "슈발베 타이어 있나요",
                "5개년 계획표인가요",
                "이 색 미쳤네요",
                "흰색이라 금방 더럽네요",
                "이 제품은 개쓰레기예요",
                "Torriden 세럼 있어요?",
                "slalom 스키 있나요",
                "EM발효 비누예요?",
                "시밝 손세정제 있어요?",
                "Shiba 인형 귀여워요",
                "ㅁㅊㄴ 가격 실화예요?",
                "화병/신발장 세트예요?",
                "미친...넘 예뻐요",
                "3시/발라 보는 시간인가요",
                "값이 얇은 옷보다 싸네요",
                "애인 선물로 샀어요",
                "제 인생 코트예요",
                "장인이 만든 가방인가요",
                "장애인 할인 되나요?",
                "저리노 ㅋㅋ",
                "개새우 있어요?",
                "두 개 새 상품으로 주세요",
                "몇 개새로 왔어요?",
                "몇 개 새연필이에요?",
                "날개새 그림 예뻐요",
                "스티커가 쉬벗겨져요",
                "가방 다 뒤져서 찾았어요",
                "ㅗㅜㅑ 예쁘다",
                "미친 년말 세일",
                "미친 놈코어 룩",
                "작년과 같은 년도인가요",
                "둘이먹다 하나가죽어도 모를 맛",
                "밖에 나가 뒤져 봐도 이 가격 없어요",
                "개/새 겸용이에요?",
                "개,새들도 먹나요",
                "감사합니다 ㅎㅎㅎㅗ",
                "ㅗㅜ 이쁘다",
                "안녕하세요 ^ㅗ^",
                "한 병(시나몬) 주세요",
                "슈붕신상 나왔어요?",
                "2개새키보드 세트인가요"
            })
    void allows(String text) {
        assertThat(filter.matches(text)).isFalse();
    }

    @ParameterizedTest(name = "T-348-2 쏘아붙이는 말뿐이면 막는다: {0}")
    @ValueSource(
            strings = {
                "꺼져",
                "꺼 져!!",
                "꺼져라 ㅋㅋ",
                "ㅋㅋ 꺼져",
                "꺼져 꺼져",
                "꺼ㅋㅋ져",
                "나가",
                "나가쇼ㅋ",
                "죽어ㅠㅠ",
                "뒤지셈 ㅋㅋ",
                "개못생겼다...",
                "ㅁㅊ"
            })
    void blocksAlone(String text) {
        assertThat(filter.matches(text)).isTrue();
    }

    @ParameterizedTest(name = "T-348-2 쏘아붙이는 말이 든 멀쩡한 글은 막지 않는다: {0}")
    @ValueSource(
            strings = {
                "화면이 꺼져요",
                "꺼져 있는데 어떻게 켜요?",
                "나가는 문이 어디예요?",
                "올이 나가요",
                "저 이제 나가요",
                "못생겼어요 이 색은",
                "70 나가",
                "ㅁㅊ 50%",
                "ㅁㅊ 예쁘다",
                "ㅋㅋㅋㅋ",
                "!!"
            })
    void allowsWithOtherWords(String text) {
        assertThat(filter.matches(text)).isFalse();
    }

    @ParameterizedTest(name = "T-200 줄을 나눠도 막는다: {0}")
    @ValueSource(
            strings = {
                "개/머 | 저리노 ㅋㅋ",
                "시 | 발",
                "시 | ㅋㅋ | 발",
                "시 | ㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋㅋ | 발",
                "시 | 발 뭐야",
                "대박 | ㅅ | ㅂ",
                "개 | 새 | 끼",
                "100 | 개새 | 끼",
                "미친 | 놈인가 봐요",
                "병 | sin이네",
                "개 | 새 | 년",
                "붕 | 신"
            })
    void blocksAcrossLines(String lines) {
        assertThat(matchesLines(lines)).isTrue();
    }

    @ParameterizedTest(name = "T-42 줄을 나눈 멀쩡한 말은 막지 않는다: {0}")
    @ValueSource(
            strings = {
                "우유 한 병 | 신청할게요",
                "저녁 8시 | 발송 맞죠?",
                "오후3시 | 발송돼요?",
                "오후3시 | 발라 보나요?",
                "오늘 | 3시발송 | 맞죠?",
                "저녁 | 8시 | 발송 맞죠?",
                "두 | 시 | 발송돼요?",
                "올해 | 5개년 계획표인가요",
                "몇 시 | 발송돼요?",
                "몇 시 | 발 볼 넓어요?",
                "병 | ***-****-**** | 신청해요",
                "다시 | 발라 봐 주세요",
                "강아지 | 새끼도 먹어요?",
                "짱!! | 개예뻐요",
                "짱!! | 개 예뻐요",
                "미친 | 넘 예뻐요",
                "미친 | (1년 보증이래요)",
                "후 | 장바구니에 담았어요",
                "야 | 설마 품절이에요?",
                "자 | 위에 거 보여 주세요",
                "또 | 라이브 하나요?",
                "또 | 라이언 인형 있어요?",
                "화병 | 신발장",
                "이거 몇 개 | 새 | 년도 상품",
                "개 | 새 나왔어요?",
                "붕어 | 신나요",
                "지 인@ | 생마냥",
                "장 | 애인이네 | ㅋㅋ",
                "꺼 | 져요 화면이",
                "ㄱㅅ | 기본 구성이 뭐예요?",
                "ㄱㅅ | 끼고 자도 돼요?",
                "ㄱㅅ!! | 기모 있어요?",
                "ㄱㅅ | SUS304 맞아요?",
                "ㄱㅅ | 년식이 어떻게 돼요?"
            })
    void allowsAcrossLines(String lines) {
        assertThat(matchesLines(lines)).isFalse();
    }

    private boolean matchesLines(String lines) {
        List<String> written = List.of(lines.split(" \\| "));
        int last = written.size() - 1;
        return filter.matches(written.subList(0, last), written.get(last));
    }
}
