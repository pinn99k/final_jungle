package com.tcomuse.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** 소리를 끄는 진짜 목록으로 본다. 목록의 말은 파일에서 읽으므로 목록을 바꿔도 고치지 않는다. */
class SpeechProfanityTest {

    /** 판매 말 두 개가 붙어 적히면 똑같은 글자가 생기는 말. 뒤에 조사나 말끝이 붙으면 가릴 수 없어서 걸지 않는다. */
    private static final Set<String> MADE_BY_SALES_WORDS =
            Set.of("시발", "씨발", "씨팔", "엠창", "병신", "개새끼");

    private final SpeechProfanity profanity = new SpeechProfanity();

    @ParameterizedTest(name = "T-176 멀쩡한 말이다: {0}")
    @ValueSource(
            strings = {
                "지민 씨 발 사이즈 몇이에요",
                "지민 씨 발에 잘 맞네요",
                "민수 씨 팔 길이에 맞아요",
                "아저씨 발 사이즈도 있어요",
                "열 시 발 마사지기 방송으로 돌아올게요",
                "다섯 시 발 마사지기 특가예요",
                "세 시 발송 마감입니다",
                "오늘 세 시 발 빠르게 주문하세요",
                "몇 시 발 비행기예요",
                "열 시 팔 토시 방송 있어요",
                "음료 두 병 신 제품으로 드려요",
                "세 병 신상 세트예요",
                "이 병 신제품이에요",
                "혹시 발송은 언제 되나요",
                "다시 발라 주세요",
                "역시 발림성이 좋아요",
                "다시 발매된 상품이에요",
                "수박 씨 발라 먹기 편해요",
                "수박 씨발라 먹기 편해요",
                "씨발라낸 대추예요",
                "씨발린 대추 한 봉지",
                "이 신발 정말 편해요",
                "신발 밑창이 두꺼워요",
                "식빵 구울 때 좋아요",
                "여기가 이 브랜드의 시발점이에요",
                "이시발점에서 시작했어요",
                "새끼손가락에 끼는 반지예요",
                "강아지 새끼 때부터 쓸 수 있어요",
                "개 새끼 사료도 있어요",
                "시바견 인형이에요",
                "이 시발택시 모형 귀엽죠",
                "병신년에 만든 와인이에요",
                "건강식품 세 병 드려요",
                "한 병 신청하실 분",
                "미친 가격이에요",
                "이거 진짜 미쳤어요",
                "지난번보다 만 원 싸요",
                "맛 좋네요 진짜 좋아요",
                "니트 애 미리 입혀 보세요",
                "어머니에 미안하지 않은 선물",
                "어머니에미안한 마음을 담아",
                "쌍 연결 고리예요",
                "십팔만 원에 드려요",
                "열여덟 개 남았어요",
                "씹는 맛이 살아 있어요",
                "씹을수록 고소해요",
                "조까지 맞춰 드려요",
                "엠보싱 창이 있어요",
                "느긋하게 드세요",
                "개 한 마리 새로 끼워 드려요",
                "개 새로 나온 끼니 세트",
                "시 발표회에 입기 좋아요",
                "시 발행 기념 상품이에요",
                "아 시 발표가 났네요",
                "아 씨 이거 빨리 나가네요",
                "아 발이 편해요",
                "야 이 신발 봐요",
                "이 씨 발 치수 알려 주세요",
                "아 시원하다 발에 붙이세요",
                "개시발표회 영상이에요",
                "이 시 발라드 음반이에요",
                "아 병 신경 써서 포장했어요",
                "좆아요 눌러 주세요",
                "이거 좋같이 보여도 좋아요",
                "호로록 새끼 문어 라면",
                "니에게 미안해",
                "니트에 미니스커트",
                "아 두 병 신 제품으로 드려요",
                "아 지민 씨 발 사이즈 여쭤볼게요",
                "코리아 시 발 모양 조형물이에요",
                "이야 씨 발 바르셨네요",
                "다시 발송해 드릴게요",
                "혹시 발송이 늦으면 말씀해 주세요",
                "여기가 유행의 시발점이네요",
                "삼 개 새 상품으로 드려요",
                "아 새 병 신 상품이에요",
                "아, 씨 팔 때는 열 알씩 포장해요",
                "아, 병 신 디자인 나왔어요",
                "아 병 신 거 있어요",
                "아 엠 창 넓은 거요",
                "야 시 발 모양 조형물 봐요",
                "보온병신상품",
                "꽃병신제품",
                "한병신청하실 분",
                "질병신고",
                "두 병신상품 드려요",
                "조개새끼",
                "물개새끼 인형이에요",
                "이 두 병신거예요",
                "소주 세 병신거라 못 드려요",
                "두 병신거예요",
                "레몬청 세 병신것",
                "한 병신이 나네요",
                "꽃병신 상품이에요",
                "베개새끼 고양이 무늬예요",
                "번호로새끼 고양이를 골라 주세요"
            })
    void ignoresOrdinaryWords(String said) {
        assertThat(profanity.find("", said)).isEmpty();
        // 받아쓰기는 띄어 쓴 어느 자리에서든 줄을 나눌 수 있다.
        for (int i = said.indexOf(' '); i >= 0; i = said.indexOf(' ', i + 1)) {
            String before = said.substring(0, i);
            String after = said.substring(i + 1);
            assertThat(profanity.find("", before)).as(before).isEmpty();
            assertThat(profanity.find("", after)).as(after).isEmpty();
            assertThat(profanity.find(before, after)).as(before + " / " + after).isEmpty();
        }
    }

    @ParameterizedTest(name = "T-176 붙여 적은 판매 말이다: {0}")
    @ValueSource(
            strings = {
                "디엠창 열어 주세요",
                "언니애미야 아니고 이모예요",
                "주니애미 선물이에요",
                "주머니에미니 거울 들어가요",
                "꽃병 신상품은 세 가지예요",
                "소주 두 병 신선하게 보내 드려요",
                "간장 한 병 신제품으로 바꿔 드려요",
                "보온병 신규 색상 들어왔어요",
                "이 병 신상이라 인기예요",
                "젖병 신생아부터 쓰세요",
                "향수 세 병 신부 선물이에요",
                "세럼 두 병 신인 배우가 써요",
                "오늘 두 시 발송분까지 담아 드려요",
                "다섯 시 발열 조끼 방송 있어요",
                "열 시 발샴푸 방송해요",
                "아 이 시 발표 언제예요",
                "지민 씨 발볼이 넓으시죠",
                "지민 씨 바로 보내 드릴게요",
                "지민 씨 발이 편하대요",
                "지민 씨 발에 딱 맞아요",
                "포도 씨 발아율이 높아요",
                "텃밭에 심은 고추, 씨 발아 잘 돼요",
                "반지 세 개 새끼손가락용이에요",
                "키링 네 개 새끼토끼예요",
                "양말 다섯 쌍 놓치지 마세요",
                "장갑 두 쌍 년중 특가예요",
                "사이즈 엠 창고에 남았어요",
                "지민 씨 팔찌 예뻐요",
                "지민 씨 팔에 발라 보세요",
                "참깨 씨 팔고 있어요",
                "빈 병 신고하면 환급돼요",
                "간장 병 신식으로 바뀌었어요",
                "도윤 씨 발차기도 되는 바지예요",
                "니트 엠 창백한 피부에도 어울려요",
                "수저 네 쌍 년식 상관없어요",
                "가격이 미친 새끼양 가죽이에요",
                "소리가 느금 마이크 문제예요",
                "간장 두 병 신은 거예요",
                "식초 두 병 신네요",
                "오미자 두 병 신이라 물에 타 드세요",
                "지민 씨 발이라 편해 보여요",
                "세 시 발인데 자리 남았어요",
                "민수 씨 발처럼 큰 분도 돼요",
                "민수 씨 팔이에요",
                "들깨 씨 팔네요",
                "식초병 신년 세트예요",
                "컵라면병 신 제품이에요",
                "이 병 신년 선물로 좋아요",
                "민수 씨 팔년 전 사진이에요",
                "풍산개 새끼 사진 엽서예요",
                "민수 씨 팔아 드릴게요",
                "참깨 씨 팔아 드려요",
                "사이즈 엠 창이에요",
                "개 새끼는 사료를 따로 먹여요",
                "개 새끼가 먹기 좋은 사료예요",
                "사이즈 3호로 새끼는 커요",
                "이거 두 개지 랄프로렌은 아니에요"
            })
    void ignoresJoinedSalesWords(String said) {
        for (int i = said.indexOf(' '); i >= 0; i = said.indexOf(' ', i + 1)) {
            String joined = said.substring(0, i) + said.substring(i + 1);
            assertThat(profanity.find("", joined)).as(joined).isEmpty();
        }
    }

    @ParameterizedTest(name = "T-176 수를 센 쌍의 연도다: {0}")
    @ValueSource(
            strings = {
                "한", "두", "세", "네", "다섯", "여섯", "일곱", "여덟", "아홉", "열", "열한", "열두", "열세", "열네",
                "열다섯", "열여섯", "열일곱", "열여덟", "열아홉", "스무", "스물한", "스물두", "서른", "마흔", "쉰", "예순", "일흔",
                "여든", "아흔", "몇", "여러", "한두", "두세", "서너", "너덧", "대여섯", "예닐곱", "3", "12"
            })
    void ignoresYearAfterPairs(String count) {
        String year = "쌍년도 표시예요";
        assertThat(profanity.find("", "접시 " + count + " " + year)).isEmpty();
        assertThat(profanity.find("", "접시 " + count + year)).isEmpty();
        assertThat(profanity.find("접시 " + count, year)).as("두 줄").isEmpty();
        assertThat(profanity.find(year, "다음 상품이에요")).as("셋째 줄이 왔다").isEmpty();
        assertThat(profanity.find("", year)).as("같은 줄이 다시 왔다").isEmpty();
    }

    @ParameterizedTest(name = "T-176 번호와 동물의 새끼다: {0}")
    @ValueSource(strings = {"삼", "사", "육", "칠", "팔", "구", "십", "십이", "이십오", "백오", "3", "12", "25"})
    void ignoresBabyAnimalAfterNumber(String number) {
        for (String said :
                List.of(
                        "이 옷 " + number + " 호로새끼 고양이 입혀요",
                        "이 옷 " + number + "호로새끼 강아지도 돼요",
                        number + " 호로새끼는 커요",
                        number + ", 호로새끼는 커요",
                        "이 옷 " + number + ". 호로새끼 고양이 입혀요",
                        number + " 호로새끼들. 아 귀여워요")) {
            assertThat(profanity.find("", said)).as(said).isEmpty();
            for (int i = said.indexOf(' '); i >= 0; i = said.indexOf(' ', i + 1)) {
                String before = said.substring(0, i);
                String after = said.substring(i + 1);
                assertThat(profanity.find("", before)).as(before).isEmpty();
                for (String mark : List.of("", ".", ",", "?", "!", "…", "...")) {
                    assertThat(profanity.find(before + mark, after))
                            .as(before + mark + " / " + after)
                            .isEmpty();
                }
            }
        }
    }

    @ParameterizedTest(name = "T-177 채팅 목록에서 온 말이다: {0}")
    @ValueSource(strings = {"존나 비싸네", "지랄 말고", "이 또라이야", "뒤져라 진짜", "등신 같네", "짱깨 물건", "미친놈인가"})
    void findsWordsFromChatList(String said) {
        assertThat(profanity.find("", said)).isNotEmpty();
    }

    @ParameterizedTest(name = "T-177 채팅 목록의 말이다: {0}")
    @MethodSource("chatWords")
    void findsEveryChatWord(String word) {
        assertThat(profanity.find("", word)).isNotEmpty();
        assertThat(profanity.find("", "이거 " + word + ". 다음 상품이에요")).isNotEmpty();
        assertThat(profanity.find(word, "다음 상품이에요")).isEmpty();
    }

    @ParameterizedTest(name = "T-177 목록의 말이다: {0}")
    @MethodSource("words")
    void findsEveryWord(String word) {
        for (String said :
                List.of(
                        word,
                        word + ".",
                        "진짜 " + word + " 이네",
                        "아" + word,
                        "야" + word,
                        "이" + word,
                        word + "아",
                        word + "새끼야",
                        "네 " + word + "들아",
                        "두 " + word + " 별로네",
                        "이 사과 " + word + " 별로네")) {
            assertThat(profanity.find("", said)).as(said).isNotEmpty();
        }
        for (String said : List.of(word + "진짜", word + "이에요", "꽃병 " + word + "같은")) {
            assertThat(profanity.find("", said).isEmpty())
                    .as(said)
                    .isEqualTo(MADE_BY_SALES_WORDS.contains(word));
        }
    }

    @ParameterizedTest(name = "T-177 판매 말과 헷갈리지 않는다: {0}")
    @ValueSource(
            strings = {
                "이 병신아",
                "병신년아",
                "씨발년",
                "병신 같은",
                "개새끼야",
                "이런병신",
                "진짜개새끼",
                "진짜병신 제품 치워",
                "이런병신 디자인",
                "이번호로새끼",
                "저기호로새끼야",
                "무지개새끼",
                "날개새끼야",
                "들개새끼",
                "씨팔아 주제 파악해",
                "씨팔아 주먹",
                "씨팔아 드립 치지 마",
                "씨팔아 봐라",
                "네 쌍년",
                "네 쌍년아",
                "이 호로새끼",
                "이, 호로새끼",
                "아.. 호로새끼",
                "사이 호로새끼",
                "구이 호로새끼네",
                "삼 호로새끼야",
                "십이 호로새끼들아",
                "삼 호로새끼 놈아",
                "3 호로새끼야",
                "사이즈 55, 호로새끼들아",
                "3만 호로새끼"
            })
    void findsWordsNextToOthers(String said) {
        assertThat(profanity.find("", said)).isNotEmpty();
    }

    @ParameterizedTest(name = "T-177 앞줄이 아니라 이번 줄에 있을 때 걸린다: {0}")
    @MethodSource("words")
    void findsOnlyInThisLine(String word) {
        assertThat(profanity.find(word, "다음 상품이에요")).isEmpty();
        assertThat(profanity.find("다음 상품이에요", word)).isNotEmpty();
        assertThat(profanity.find(word, word)).as("앞줄과 같은 말").isNotEmpty();
        assertThat(profanity.find("포도 3.", word + "아")).as("숫자는 떼지 않는다").isNotEmpty();
    }

    @ParameterizedTest(name = "T-171 한 글자씩 띄어 적힌 말이다: {0}")
    @MethodSource("spelledOutWords")
    void ignoresSpelledOutWord(String word) {
        String letters = String.join(" ", word.split(""));
        for (String lead : List.of("", "아 ", "야 ", "아, ", "이거 진짜 ")) {
            for (String said : List.of(lead + letters, lead + letters + " 다음 상품이에요")) {
                assertThat(profanity.find("", said)).as(said).isEmpty();
                for (int i = said.indexOf(' '); i >= 0; i = said.indexOf(' ', i + 1)) {
                    String before = said.substring(0, i);
                    String after = said.substring(i + 1);
                    assertThat(profanity.find(before, after)).as(before + " / " + after).isEmpty();
                }
            }
        }
    }

    static Stream<String> words() throws IOException {
        return words("speech/profanity.yml");
    }

    static Stream<String> chatWords() throws IOException {
        // 이 말은 판매 말에도 나와서 뒤에 글자가 붙었을 때만 건다.
        return words("chat/profanity.yml").filter(word -> !word.equals("느금"));
    }

    /** 한 글자만으로 욕인 말이 들어 있으면 띄어 적혀도 그 글자가 걸린다. */
    static Stream<String> spelledOutWords() throws IOException {
        return Stream.concat(words(), chatWords())
                .distinct()
                .filter(word -> word.chars().noneMatch(letter -> "좆썅ㅄ".indexOf(letter) >= 0));
    }

    private static Stream<String> words(String list) throws IOException {
        try (var file = new ClassPathResource(list).getInputStream()) {
            Map<String, List<String>> lists = new Yaml().load(file);
            return Stream.concat(lists.get("starts").stream(), lists.get("anywhere").stream());
        }
    }
}
