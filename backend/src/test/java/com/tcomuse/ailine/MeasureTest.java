package com.tcomuse.ailine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MeasureTest {

    @ParameterizedTest(name = "T-365-2 같은 값이다: {0} = {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "45,000원 | 4만 5천 원",
                "45000원 | 사만 오천 원",
                "4만5천원 | 사만오천원",
                "129,000원 | 십이만 구천 원",
                "10,000원 | 만 원",
                "1,250,000원 | 백이십오만 원",
                "12,500원 | 만 이천오백 원",
                "88cm | 팔십팔 센티",
                "88cm | 880mm",
                "1.2kg | 1,200그램",
                "1.2kg | 1킬로 200그램",
                "1.2kg | 일점이 킬로",
                "500ml | 0.5리터",
                "2시간 | 두 시간",
                "90분 | 1시간 30분",
                "24시간 | 스물네 시간",
                "2년 | 24개월",
                "1주일 | 7일",
                "2일 | 이틀",
                "50% | 반값",
                "30% | 삼십 퍼센트",
                "3겹 | 세 겹",
                "20개 | 스무 개",
                "7벌 | 일곱 벌",
                "75개 | 일흔다섯 개",
                "7일 | 일주일",
                "2세트 | 두 묶음",
                "2상자 | 두 박스",
                "오후 2시 | 두 시까지",
                "3.5cm | 3센티 반",
                "220cm | 2미터 20"
            })
    void sameValues(String one, String other) {
        Measure read = only(one);
        assertThat(only(other)).satisfies(each -> assertThat(each.sameAs(read)).isTrue());
    }

    @ParameterizedTest(name = "T-365-2 다른 값이다: {0} ≠ {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "45,000원 | 4만 원",
                "88cm | 88mm",
                "700g | 700ml",
                "3일 | 3개월",
                "5등급 | 5단계",
                "10평 | 10제곱미터",
                "2시 | 2시간"
            })
    void differentValues(String one, String other) {
        assertThat(only(one).sameAs(only(other))).isFalse();
    }

    @ParameterizedTest(name = "T-365-2 수가 아니다: {0}")
    @ValueSource(
            strings = {
                "만나서 반가워요",
                "천천히 둘러보세요",
                "이 원단이 참 좋아요",
                "일단 한번 보세요",
                "이 주문은 지금 받아요",
                "사이즈가 궁금하신 분",
                "오늘도 오신 분들 반가워요",
                "가격이 만만하죠",
                "구경하러 오세요",
                "이 분이 물어보셨어요"
            })
    void notNumbers(String text) {
        assertThat(Measure.read(text)).isEmpty();
    }

    private static Measure only(String text) {
        List<Measure> read = Measure.read(text);
        assertThat(read).as(text).hasSize(1);
        return read.getFirst();
    }
}
