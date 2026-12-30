package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.support.IntegrationTest;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** 처음 넣은 사전으로 문장을 알아듣는지 본다. 사전을 고치다 다른 문장이 깨지면 여기서 드러난다. */
@IntegrationTest
class SentenceParserTest {

    private static final Understood.Not NOTHING =
            new Understood.Not(
                    List.of(), List.of(), List.of(), List.of(), List.of(), Price.ANY, List.of());

    @Autowired private SearchVocabulary vocabulary;
    @Autowired private JdbcClient jdbc;

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-63 문장에서 종류, 색, 태그를 알아듣는다")
    @CsvSource({
        "검정경량패딩, 패딩, 검은색, 얇은",
        "검정 경량 패딩, 패딩, 검은색, 얇은",
        "10만원이하검정가방, 가방, 검은색, ''",
        "캠핑용접이식의자, 의자, '', 캠핑용|접이식",
        "강아지옷걸이, 옷걸이, '', 강아지용",
        "검은색인데 너무 두껍지 않고 출근할 때 입기 좋은 패딩, 패딩, 검은색, 얇은|출근용",
        "한겨울에도 안 추운 롱코트, 코트, '', 겨울용|따뜻한",
        "코트 안에 껴입을 수 있게 얇은 니트, 니트, '', 얇은",
        "여행 갈 때 들기 좋은 가방 카키색으로, 가방, 초록색, 여행용",
        "아침에 달리기할 때 신을 운동화, 운동화, '', 운동용",
        "무선이어폰, 이어폰, '', 무선",
        "니트 원피스, 원피스, '', ''",
        "컵을, 컵, '', ''"
    })
    void understands(String sentence, String kind, String color, String tags) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(read.colors()).isEqualTo(split(color));
        assertThat(read.tags()).isEqualTo(split(tags));
        assertThat(read.unknown()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-213-7 쓰임새로 풀어 쓴 말을 그 종류로 알아듣는다")
    @CsvSource({
        "잠잘 때 입는 옷, 잠옷",
        "수영할 때 입는 옷, 수영복",
        "운동할 때 입는 바지, 트레이닝복",
        "신생아가 입는 옷, 아기옷",
        "강아지가 입는 옷, 반려동물옷",
        "등산할 때 신는 신발, 등산화",
        "운동할 때 신는 신발, 운동화",
        "비 올 때 신는 신발, 장화",
        "집에서 신는 신발, 슬리퍼",
        "비 올 때 쓰는 거, 우산",
        "목에 두르는 거, 목도리",
        "햇빛 막아주는 크림, 선크림",
        "설거지할 때 쓰는 세제, 주방세제",
        "빨래할 때 쓰는 세제, 세탁세제",
        "반찬 담는 통, 밀폐용기",
        "커피 내리는 기계, 커피머신",
        "빵 굽는 기계, 토스터",
        "밥 짓는 기계, 밥솥",
        "빨래 말리는 기계, 건조기",
        "머리 말리는 기계, 드라이기",
        "수염 깎는 기계, 면도기",
        "몸무게 재는 거, 체중계",
        "혈압 재는 기계, 혈압계",
        "열 재는 거, 체온계",
        "캠핑할 때 앉는 의자, 캠핑의자",
        "벽에 거는 시계, 인테리어시계",
        "모기 잡는 기계, 모기퇴치기"
    })
    void understandsDescription(String sentence, String kind) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(read.unknown()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-65 다른 말의 일부를 그 상품으로 알아듣지 않는다")
    @CsvSource({"니트릴장갑, 고무장갑", "구두약, 구두약", "블랙박스, 블랙박스", "휴지, 휴지", "만두, 만두", "가방끈, ''", "컵홀더, ''"})
    void doesNotCutWords(String sentence, String kind) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).isEqualTo(split(kind));
        assertThat(read.colors()).isEmpty();
        assertThat(read.unknown()).isEqualTo(kind.isEmpty() ? List.of(sentence) : List.of());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-65 띄어 쓴 다음 낱말을 가운데서 끊지 않고, 띄어 쓴 한 낱말은 이어 읽는다")
    @CsvSource({
        "라운드 티셔츠, 티셔츠, '', '', ''",
        "검은 라운드 티셔츠, 티셔츠, '', '', ''",
        "롱 패딩, 패딩, 롱패딩, '', ''",
        "롱 패딩을, 패딩, 롱패딩, '', ''",
        "롱 패딩인데요, 패딩, 롱패딩, '', ''",
        "'롱, 패딩', 패딩, '', '', 롱",
        "노트 북 가방, 가방, '', 노트북, ''",
        "노트 북가방, 가방, '', 노트북, ''",
        "신발 장식, 구두|등산화|부츠|샌들|슬리퍼|운동화|장화|골프화, '', '', 장식",
        "신발 장에, 수납장, 신발장, '', ''"
    })
    void keepsNextToken(String sentence, String kind, String narrow, String front, String unknown) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).isEqualTo(split(kind));
        assertThat(read.narrow()).isEqualTo(split(narrow));
        assertThat(fronts(read)).isEqualTo(split(front));
        assertThat(read.unknown()).isEqualTo(split(unknown));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-65 다른 종류 앞의 재료와 모양은 찾는 것을 좁히지 않는다")
    @CsvSource({
        "좋은 원단 커튼, 커튼, 원단",
        "거즈 이불, 이불, 거즈",
        "튜브 크림, 크림, 튜브",
        "유튜브 조명, 조명, ''",
        "린넨 원단, 원단, 린넨",
        "거즈, 구급용품, ''"
    })
    void readsMaterialAsModifier(String sentence, String kind, String unknown) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(read.fronts()).isEmpty();
        assertThat(read.hints()).isEmpty();
        assertThat(read.unknown()).isEqualTo(split(unknown));
    }

    @Test
    @DisplayName("T-63 넓은 말은 새 종류까지 함께 가리킨다")
    void readsWideWords() {
        assertThat(names(read("신발").kinds())).contains("골프화");
        assertThat(names(read("세제").kinds())).containsExactlyInAnyOrder("세탁세제", "주방세제", "청소세제");
        assertThat(names(read("사무용품").kinds())).contains("노트", "볼펜", "사무용품");
        assertThat(names(read("기타").kinds())).containsExactlyInAnyOrder("통기타", "일렉기타");
        assertThat(names(read("영양제").kinds())).contains("비타민", "콜라겐");
        assertThat(names(read("킥보드 보호장구").kinds())).containsExactly("보호대");
        assertThat(read("수영모자").narrow()).containsExactly("수영모");
    }

    @Test
    @DisplayName("T-64 없어야 하는 음식은 이름에 없다고 맞는 것으로 보지 않는다")
    void doesNotPromiseAbsentFood() {
        assertThat(read("밀가루 없는 빵").unknown()).containsExactly("밀가루");
        assertThat(read("밀가루 없는 빵").ignored()).isEmpty();
        assertThat(read("후드 없는 패딩").unknown()).isEmpty();
    }

    @Test
    @DisplayName("T-65 뒷말을 붙여 써도 앞의 말을 알아듣는다")
    void readsAcrossMissingSpace() {
        assertThat(read("두껍지 않은패딩").not().tags()).isEqualTo(read("두껍지 않은 패딩").not().tags());
        assertThat(read("두껍지 않은패딩").unknown()).isEmpty();
        assertThat(read("방수 되는신발").tags()).containsExactly("방수");
        assertThat(read("비 오는 날에도 신을 장화").tags()).containsExactly("방수");
    }

    @Test
    @DisplayName("T-64 빼 달라는 말을 원하는 것으로 알아듣지 않는다")
    void understandsNegation() {
        Understood coat = read("빨간색도 검정도 말고 코트");
        assertThat(coat.not().colors()).containsExactly("빨간색", "검은색");
        assertThat(coat.colors()).isEmpty();

        Understood shoes = read("운동용 말고 평소에 신을 운동화");
        assertThat(shoes.not().tags()).containsExactly("운동용");
        assertThat(shoes.tags()).containsExactly("데일리");

        Understood shirt = read("흰색 아니고 검은색 셔츠");
        assertThat(shirt.colors()).containsExactly("검은색");
        assertThat(shirt.not().colors()).containsExactly("흰색");

        Understood knit = read("검은색 세탁기 안 되는 니트");
        assertThat(knit.colors()).containsExactly("검은색");
        assertThat(names(knit.kinds())).containsExactly("니트");

        Understood bag = read("방수 안 되는 에코백");
        assertThat(bag.tags()).isEmpty();
        assertThat(bag.not().tags()).containsExactly("방수");

        Understood lipstick = read("빨간 립스틱 말고 핑크로");
        assertThat(names(lipstick.kinds())).containsExactly("립스틱");
        assertThat(lipstick.colors()).containsExactly("분홍색");
        assertThat(lipstick.not().colors()).containsExactly("빨간색");

        Understood cardigan = read("빨간 니트 말고 가디건");
        assertThat(names(cardigan.kinds())).containsExactly("가디건");
        assertThat(cardigan.colors()).as("니트의 색").isEmpty();
        assertThat(cardigan.not().colors()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-64 같은 종류에서 빼 달라는 말은 꾸미는 말만 뺀다")
    @CsvSource({
        "검은 캐리어 말고 흰 캐리어, 캐리어, 흰색, 검은색, '', ''",
        "검은캐리어말고흰캐리어, 캐리어, 흰색, 검은색, '', ''",
        "흰 캐리어 검은 캐리어 말고, 캐리어, 흰색, 검은색, '', ''",
        "빨간 립스틱 말고 핑크 립스틱, 립스틱, 분홍색, 빨간색, '', ''",
        "작은 가방 말고 큰 가방, 가방, '', '', 대형, 소형",
        "두꺼운 패딩 말고 얇은 패딩, 패딩, '', '', 얇은, 두꺼운",
        "검은 두꺼운 패딩 말고 검은 얇은 패딩, 패딩, 검은색, '', 얇은, 두꺼운",
        "빨간 니트랑 검은 가디건 말고 흰 셔츠, 셔츠, 흰색, '', '', ''",
        "검은 거 찾는데 패딩 말고 코트, 코트, 검은색, '', '', ''",
        "겨울용 모자 없는 패딩, 패딩, '', '', 겨울용, ''",
        "겨울용 패딩 모자 없음, 패딩, '', '', 겨울용, ''",
        "니트 원피스 말고 청바지, 청바지, '', '', '', ''"
    })
    void understandsNegatedKind(
            String sentence,
            String kind,
            String color,
            String notColor,
            String tag,
            String notTag) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(read.colors()).isEqualTo(split(color));
        assertThat(read.not().colors()).isEqualTo(split(notColor));
        assertThat(read.tags()).isEqualTo(split(tag));
        assertThat(read.not().tags()).isEqualTo(split(notTag));
        assertThat(read.hints()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-3 색과 태그 뒤에서 싫다고 하면 여러 말투를 모두 빼 달라는 말로 알아듣는다")
    @CsvSource({
        "검은색은 싫어요 가방, 가방, 검은색, ''",
        "가방 검은색 싫음, 가방, 검은색, ''",
        "검은색 안 돼요 가방, 가방, 검은색, ''",
        "검은색 빼줘 가방, 가방, 검은색, ''",
        "검은색 말구 가방, 가방, 검은색, ''",
        "검은색은 별로예요 가방, 가방, 검은색, ''",
        "가방 검은색은 별로, 가방, 검은색, ''",
        "검은색은 안 좋아해 가방, 가방, 검은색, ''",
        "검은색만 아니면 되는 가방, 가방, 검은색, ''",
        "검은색 필요 없는 가방, 가방, 검은색, ''",
        "검은 게 싫어 가방, 가방, 검은색, ''",
        "검은색 건 싫어 가방, 가방, 검은색, ''",
        "검은색 아니면 돼요 가방, 가방, 검은색, ''",
        "검은색 없으면 좋겠어요 가방, 가방, 검은색, ''",
        "흰색이랑 검은색은 싫어요 가방, 가방, 흰색|검은색, ''",
        "'흰색, 검은색 말고 가방', 가방, 흰색|검은색, ''",
        "매운 건 싫어 김치, 김치, '', 매운",
        "매운 거 못 먹어 김치, 김치, '', 매운",
        "매운 건 안 먹어요 김치, 김치, '', 매운",
        "안 화려한 원피스, 원피스, '', 화려한",
        "검은색 없으면 좋겠습니다 가방, 가방, 검은색, ''",
        "꽃무늬 안 들어간 원피스, 원피스, '', 꽃무늬",
        "체크무늬 없는 셔츠, 셔츠, '', 체크"
    })
    void understandsDislike(String sentence, String kind, String notColors, String notTags) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(read.not().colors()).isEqualTo(split(notColors));
        assertThat(read.not().tags()).isEqualTo(split(notTags));
        assertThat(read.colors()).isEmpty();
        assertThat(read.tags()).isEmpty();
        assertThat(read.unknown()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-4 아니라는 말이 둘이면 찾는 말로, 있어도 없어도 된다는 말은 없는 셈으로 알아듣는다")
    @CsvSource({
        "방수 안 되는 거 말고 가방, 가방, '', 방수",
        "방수 안 되는 가방 말고, 가방, '', 방수",
        "방수 안 되면 싫어 가방, 가방, '', 방수",
        "흰색 아니면 싫어 가방, 가방, 흰색, ''",
        "흰색 말고는 다 싫어 가방, 가방, 흰색, ''",
        "맵지 않은 거 말고 김치, 김치, '', 매운",
        "흰색 아니면 검은색 가방, 가방, 흰색|검은색, ''",
        "검은색 없으면 흰색 가방, 가방, 검은색|흰색, ''",
        "검은색 아님 안 돼요 가방, 가방, 검은색, ''",
        "검은색 안 되면 흰색 가방, 가방, 검은색|흰색, ''",
        "방수가 아니어도 되는 가방, 가방, '', ''",
        "방수 안 돼도 괜찮은 가방, 가방, '', ''"
    })
    void understandsDoubleNegation(String sentence, String kind, String colors, String tags) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(read.colors()).isEqualTo(split(colors));
        assertThat(read.tags()).isEqualTo(split(tags));
        assertThat(read.not()).isEqualTo(NOTHING);
        assertThat(read.unknown()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-4 아니라는 말이 셋이면 빼 달라는 말로 알아듣는다")
    @CsvSource({
        "안 매운 거 아니면 싫어요 과자, 과자, '', 매운",
        "맵지 않은 거 아니면 안 돼요 과자, 과자, '', 매운",
        "방수 안 되는 거 말고는 싫어 가방, 가방, '', 방수",
        "검은색 아닌 거 아니면 안 사요 가방, 가방, 검은색, ''"
    })
    void understandsTripleNegation(String sentence, String kind, String notColors, String notTags) {
        understandsDislike(sentence, kind, notColors, notTags);
    }

    @Test
    @DisplayName("T-215-4 알레르기 때문에 셋을 겹쳐 말해도 그 재료를 찾지 않는다")
    void refusesIngredientSaidThreeTimes() {
        Understood once = read("견과류 없는 과자");
        Understood thrice = read("견과류 없는 거 아니면 안 돼요 과자");

        assertThat(once.not()).isNotEqualTo(NOTHING);
        assertThat(thrice.not()).isEqualTo(once.not());
        assertThat(thrice.hints()).isEqualTo(once.hints());
    }

    @Test
    @DisplayName("T-215-4 뒤의 아니라는 말이 다른 종류의 것이면 앞의 말을 되살리지 않는다")
    void keepsNegationOfOtherKind() {
        Understood read = read("모자 없는 패딩 말고 코트");

        assertThat(names(read.kinds())).containsExactly("코트");
        assertThat(names(read.not().kinds())).contains("패딩");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-215-5 다른 말의 일부나 뒤의 말에 걸리는 말을 빼 달라는 말로 읽지 않는다")
    @ValueSource(
            strings = {
                "빼빼로 과자",
                "초록색 밀어서 빼는 도시락통",
                "가방 안 수납",
                "차 안 시원한 방석",
                "거실 안 시원한 방석",
                "사무실 안 시원한 방석",
                "사무실 안 무선 마우스",
                "안 무선 마우스",
                "사료 안 먹는 강아지 간식",
                "딱딱한 사료 못 먹는 강아지 사료",
                "검은색 가방 없음?",
                "가방 색깔별로",
                "가방은 별로 안 비싼 걸로",
                "끈 없는 신발",
                "검은색 가방 없나요",
                "흰색 아님 검은색 가방"
            })
    void leavesOtherWords(String sentence) {
        assertThat(read(sentence).not()).isEqualTo(NOTHING);
    }

    @Test
    @DisplayName("T-215-6 싫다는 말인지 모르거나 찾는 색과 빼는 색이 같으면 맞는 것으로 보지 않는다")
    void doubtsUnknownNegation() {
        Understood wish = read("검은색 아니길 바라는 가방");
        assertThat(wish.unknown()).contains("아니길");
        assertThat(wish.ignored()).doesNotContain("아니길");

        assertThat(read("검은색 nordic 가방").ignored()).as("no로 시작할 뿐").containsExactly("nordic");

        Understood blue = read("하늘색 말고 파란색 가방");
        assertThat(blue.colors()).containsExactly("파란색");
        assertThat(blue.not().colors()).isEmpty();
        assertThat(blue.unknown()).containsExactly("하늘색");

        Understood other = read("검은 가방 있는데 검은색 말고 다른 색으로");
        assertThat(other.not().colors()).containsExactly("검은색");
        assertThat(other.colors()).isEmpty();

        Understood all = read("검은색 다 빼고 가방");
        assertThat(all.not().colors()).containsExactly("검은색");
        assertThat(all.colors()).isEmpty();

        assertThat(read("냉동 게 말고 새우").not().tags()).as("게는 먹는 게").isEmpty();
        assertThat(read("게 없는 라면").unknown()).as("알레르기").containsExactly("게");
        assertThat(read("3만원 게 없는 라면").unknown()).containsExactly("게");
        assertThat(read("니트가 없어서 검은색 니트").ignored()).containsExactly("없어서");
        assertThat(read("검은색은 없을까요 가방").ignored()).as("있는지 묻는 말").containsExactly("없을까요");
        assertThat(read("검은색 싫증나서 흰색 가방").ignored()).containsExactly("싫증나서");
        assertThat(read("땅콩 없고 바삭한 과자").ignored()).doesNotContain("없고");
        assertThat(read("땅콩 없어야 하는 과자").ignored()).doesNotContain("없어야");
        assertThat(read("땅콩 안 들어간 초콜릿").unknown()).as("알레르기").containsExactly("땅콩");
    }

    @Test
    @DisplayName("T-64 종류를 빼 달라고 하면 넓은 말에서도 뺀다")
    void excludesKinds() {
        assertThat(names(read("패딩 말고 옷").kinds())).contains("코트").doesNotContain("패딩");
        assertThat(names(read("패딩 말고 따뜻한 거").not().kinds())).containsExactly("패딩");
        assertThat(read("백팩 말고 다른 가방").not().narrow()).containsExactly("백팩");
        Understood strawberry = read("과일 말고 딸기");
        assertThat(names(strawberry.kinds())).containsExactly("과일");
        assertThat(strawberry.not().kinds()).isEmpty();
    }

    @Test
    @DisplayName("T-63 종류의 일부만 가리키는 말과 종류 전체를 가리키는 말을 가른다")
    void understandsNarrowWords() {
        assertThat(read("검은색 백팩").narrow()).containsExactly("백팩");
        assertThat(read("배낭").narrow()).containsExactly("백팩");
        assertThat(read("가방").narrow()).isEmpty();
        assertThat(read("스웨터").narrow()).as("니트와 같은 말").isEmpty();
        assertThat(read("쿠션").narrow()).as("방석 쿠션 전체도 가리킨다").isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("T-86 찾는 것 바로 앞에 붙은 다른 종류의 말을 따로 알아듣는다")
    @CsvSource({
        "노트북 가방, 가방, 노트북",
        "노트북가방, 가방, 노트북",
        "노트북용 검은 가방, 가방, 노트북",
        "니트 원피스, 원피스, 니트",
        "랩톱 토트백 가방, 가방, 랩톱",
        "운동화 신발, 운동화, ''",
        "하객 원피스 옷, 원피스, ''",
        "신발 운동화, 운동화, ''",
        "방석 쿠션, 쿠션, ''",
        "니트에 어울리는 셔츠, 셔츠, ''",
        "노트북 볼 때 쓸 안경, 안경, ''",
        "가방이랑 지갑, 지갑, ''",
        "니트 말고 가디건, 가디건, ''",
        "'니트, 가디건', 가디건, ''",
        "니트/가디건, 가디건, ''",
        "'노트북 파우치, 가방', 가방, ''",
        "'지갑, 노트북 가방', 가방, 노트북"
    })
    void understandsFrontWord(String sentence, String kind, String front) {
        Understood read = read(sentence);

        assertThat(names(read.kinds())).containsExactly(kind);
        assertThat(fronts(read)).isEqualTo(split(front));
        assertThat(read.unknown()).isEmpty();
    }

    @Test
    @DisplayName("T-86 떨어뜨리거나 나란히 적은 말은 순서에만 쓰고, 넓게 다시 말한 것은 쓰지 않는다")
    void keepsOtherKindsAsHints() {
        assertThat(read("니트에 어울리는 셔츠").hints()).containsExactly("니트");
        assertThat(read("니트, 가디건").hints()).containsExactly("니트");
        assertThat(read("신발 운동화").hints()).isEmpty();
        assertThat(read("운동화 신발").hints()).isEmpty();
    }

    @Test
    @DisplayName("T-86 뒤의 말이 앞말의 뜻을 모두 품을 때만 넓게 다시 말한 것으로 본다")
    void keepsHeadWhenMeaningsOnlyOverlap() {
        Understood makeup = read("쿠션 화장품");
        assertThat(makeup.kinds()).isEqualTo(read("화장품").kinds());
        assertThat(makeup.hints()).containsExactly("쿠션");
        assertThat(makeup.fronts()).isEmpty();

        for (String sentence : List.of("화장품 쿠션", "옷 바지", "옷 하의", "상의 겉옷")) {
            assertThat(read(sentence).fronts()).as(sentence).isEmpty();
            assertThat(read(sentence).kinds())
                    .as(sentence)
                    .isEqualTo(read(sentence.split(" ")[1]).kinds());
        }
    }

    @Test
    @DisplayName("T-86 앞말은 가리키는 종류가 똑같은 말로만 늘린다")
    void widensFrontWord() {
        assertThat(vocabulary.sameKind("랩톱")).containsExactly("랩톱", "노트북");
        assertThat(vocabulary.sameKind("신발")).containsExactly("신발", "슈즈");
        assertThat(vocabulary.sameKind("감귤")).containsExactly("감귤", "귤");
        assertThat(vocabulary.sameKind("쿠션")).containsExactly("쿠션");
    }

    @Test
    @DisplayName("T-86 앞말을 품었지만 다른 종류인 말을 가려낸다")
    void findsLongerKinds() {
        List<Long> dress = read("원피스").kinds();

        assertThat(vocabulary.longerKinds(List.of("셔츠"), dress))
                .contains("티셔츠")
                .doesNotContain("셔츠", "셔츠원피스");
        assertThat(vocabulary.longerKinds(List.of("크림"), dress))
                .contains("아이스크림")
                .doesNotContain("수분크림");
    }

    @Test
    @DisplayName("T-63 겹치는 말은 함께 쓴 말로 앞에 놓을 뜻을 고르고, 다른 뜻도 남긴다")
    void votesForDomain() {
        Understood alone = read("쿠션");
        Understood moist = read("촉촉한 쿠션");

        assertThat(names(alone.kinds())).containsExactlyInAnyOrder("쿠션", "파운데이션");
        assertThat(alone.likelyKinds()).isEmpty();
        assertThat(names(moist.kinds())).containsExactlyInAnyOrder("쿠션", "파운데이션");
        assertThat(names(moist.likelyKinds())).containsExactly("파운데이션");
    }

    @Test
    @DisplayName("T-296-3 띄어 쓴 낱말이 종류이면 태그로 이어 읽지 않는다")
    void keepsKindInsideTag() {
        Understood spaced = read("피아노 연습");
        assertThat(names(spaced.kinds())).containsExactly("피아노");
        assertThat(spaced.tags()).isEmpty();

        assertThat(SentenceParser.parse("피아노연습", vocabulary::find, true).tags())
                .containsExactly("피아노연습");
        assertThat(read("커피 내리는 주전자").tags()).as("커피는 주전자를 꾸민다").isEmpty();
        assertThat(read("빨대 달린 텀블러").tags()).containsExactly("빨대달린");
    }

    @Test
    @DisplayName("T-296-3 띄어 쓴 앞 낱말의 끝과 뒤 낱말을 이어 다른 말로 읽지 않는다")
    void doesNotCutAcrossSpace() {
        Understood carnival = read("카니발 매트");
        assertThat(carnival.kinds()).as("발매트가 아니다").isEmpty();
        assertThat(carnival.tags()).containsExactly("카니발");
        assertThat(names(read("겨울용롱 패딩").kinds())).containsExactly("패딩");
    }

    @Test
    @DisplayName("T-296-2 다른 분야의 말로 잘려 잊은 조각은 붙어 있는 글자와 다시 이어 본다")
    void joinsForgottenPieces() {
        assertThat(read("무실리콘 샴푸").unknown()).containsExactly("무실리콘");
    }

    @Test
    @DisplayName("T-296-2 다른 분야의 긴 말이 전부터 읽던 말을 가리지 않는다")
    void keepsWordsInsideOtherDomain() {
        assertThat(read("무선마이크 헤드셋").tags()).contains("무선");
        assertThat(read("유기농 아닌 기저귀").not().tags()).as("빼 달라는 말은 분야를 안 가린다").contains("유기농");
        assertThat(read("아이스팩").kinds()).as("한 글자 '팩'은 앞말이 아는 말일 때만 믿는다").isEmpty();
    }

    @Test
    @DisplayName("T-65 뜻을 알 수 없는 글도 오류 없이 모르는 말로 남긴다")
    void survivesNonsense() {
        assertThat(read("asdf").unknown()).containsExactly("asdf");
        for (String text : List.of("!!!", "ㅋㅋㅋ", "%_'\\", "말고", "🧥", "가".repeat(100))) {
            assertThat(read(text).kinds()).as(text).isEmpty();
        }
    }

    private Understood read(String sentence) {
        return SentenceParser.parse(sentence, vocabulary::find);
    }

    private static List<String> fronts(Understood read) {
        return read.fronts().stream().map(front -> front.same().getFirst()).toList();
    }

    private List<String> names(List<Long> kindIds) {
        return kindIds.stream()
                .map(id ->
                        jdbc.sql("SELECT name FROM product_kinds WHERE id = :id")
                                .param("id", id)
                                .query(String.class)
                                .single())
                .toList();
    }

    private static List<String> split(String text) {
        return text.isEmpty() ? List.of() : Arrays.asList(text.split("\\|"));
    }
}
