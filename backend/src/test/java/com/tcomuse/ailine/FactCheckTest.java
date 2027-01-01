package com.tcomuse.ailine;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductEvidence.Answer;
import com.tcomuse.product.ProductOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

class FactCheckTest {

    private static final FactWords WORDS = FactWords.read();

    /** 네이비 L만 다 팔렸다. */
    private static final ProductEvidence VEST =
            new ProductEvidence(
                    7,
                    "가벼운 오리털 조끼",
                    "패딩",
                    45_000,
                    "안쪽에 주머니가 2개 있고, 손세탁할 수 있어요.",
                    List.of(
                            new ProductOption("네이비", "M", 3),
                            new ProductOption("네이비", "L", 0),
                            new ProductOption("베이지", "M", 4),
                            new ProductOption("베이지", "L", 5)),
                    List.of(
                            text("material", "소재", "겉감 나일론 100%, 안감 폴리에스터 100%"),
                            text("filling", "충전재", "오리 솜털 80%, 깃털 20%"),
                            text("country", "제조국", "베트남"),
                            text("weight", "무게", "420g"),
                            text(
                                    "sizeGuide",
                                    "사이즈표",
                                    "M: 가슴둘레 106cm, 총장 60cm\nL: 가슴둘레 112cm, 총장 62cm"),
                            text("warranty", "품질 보증 기준", "산 날부터 1년"),
                            choice("waterproof", "방수", "생활 방수"),
                            choice("season", "계절", "겨울")));

    /** 다 팔렸다. */
    private static final ProductEvidence STEW =
            new ProductEvidence(
                    8,
                    "얼큰 김치찌개",
                    "즉석식품",
                    12_900,
                    "끓는 물에 5분만 데우면 돼요. 지금 10% 할인해요.",
                    List.of(new ProductOption(null, null, 0)),
                    List.of(
                            text(
                                    "ingredients",
                                    "원재료명과 함량",
                                    "김치 40%(국산), 돼지고기 20%(미국산), 두부 10%(국산)"),
                            text("volume", "용량", "500g"),
                            choice("storage", "보관 방법", "냉장"),
                            choice("spicy", "매운 정도", "매워요"),
                            choice("microwave", "전자레인지", "쓸 수 없어요")));

    @ParameterizedTest(name = "T-365-2 상품 정보와 다르다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "오늘 가격은 3만 9천 원이에요. | p7.price",
                "사만 오천 원이 아니라 사만 원이에요. | p7.price",
                "3만 원대로 만나 보세요. | p7.price",
                "4만 원도 안 해요. | p7.price",
                "무게가 겨우 320g이에요. | p7.무게",
                "반 킬로도 안 되는 300그램이에요. | p7.무게",
                "품질 보증은 2년이에요. | p7.품질 보증 기준",
                "L은 가슴둘레가 106cm예요. | p7.사이즈표",
                "M 총장은 62cm예요. | p7.사이즈표",
                "솜털이 90%나 들어 있어요. | p7.충전재",
            })
    void wrongNumbers(String said, String fact) {
        assertBlocked(said, VEST, Reason.MISMATCH, fact);
    }

    @ParameterizedTest(name = "T-365-2 상품 정보와 같다: {0}")
    @ValueSource(
            strings = {
                "오늘 가격은 45,000원이에요.",
                "사만 오천 원에 드려요.",
                "4만 원대예요.",
                "5만 원이 안 돼요.",
                "무게가 420그램밖에 안 나가요.",
                "0.42킬로예요.",
                "M은 가슴둘레가 106cm, 총장이 60cm예요.",
                "L은 가슴둘레 112센티예요.",
                "솜털 80%에 깃털 20%예요.",
                "보증은 1년이에요.",
                "보증 기간은 12개월이에요.",
                "주머니가 두 개 있어요.",
                "색상은 두 가지예요."
            })
    void rightNumbers(String said) {
        assertNotBlocked(said, VEST);
    }

    @ParameterizedTest(name = "T-365-3 상품 정보에 없는 숫자다: {0}")
    @ValueSource(
            strings = {
                "오늘만 20% 할인해요.",
                "영하 15도에도 괜찮아요.",
                "빨리 말라서 30분이면 입어요.",
                "배송은 이틀이면 가요.",
                "필파워가 800와트예요."
            })
    void numbersNobodyWrote(String said) {
        FactCheck.Found found = check(said, VEST);
        assertThat(found.reason()).as(said).isIn(Reason.UNSUPPORTED, Reason.MISMATCH);
    }

    @ParameterizedTest(name = "T-365-4 같은 칸의 다른 값이다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "네, 거위털이에요. | p7.충전재",
                "구스다운으로 채웠어요. | p7.충전재",
                "안에 거위 솜털이 들어 있어요. | p7.충전재",
                "겉감은 면 소재예요. | p7.소재",
                "진짜 가죽으로 만들었어요. | p7.소재",
                "국내에서 만들었어요. | p7.제조국",
                "국산이라 믿을 수 있어요. | p7.제조국",
                "중국산이에요. | p7.제조국",
                "완전 방수예요. | p7.방수",
                "여름용이에요. | p7.계절",
                "빨간색도 있어요. | p7.색상",
                "XL 사이즈도 준비되어 있어요. | p7.파는 크기"
            })
    void wrongChoices(String said, String fact) {
        assertBlocked(said, VEST, Reason.MISMATCH, fact);
    }

    @ParameterizedTest(name = "T-365-4 막지 않는다: {0}")
    @ValueSource(
            strings = {
                "오리털이에요.",
                "덕다운으로 채웠어요.",
                "베트남에서 만들었어요.",
                "겉감은 나일론 소재예요.",
                "생활 방수가 돼요.",
                "가벼운 비에는 방수가 돼요.",
                "겨울용이에요.",
                "네이비랑 베이지 두 가지 색이 있어요.",
                "M이랑 L 사이즈가 있어요.",
                // 아니라는 말
                "거위털은 아니에요.",
                "거위털이 아니라 오리털이에요.",
                "완전 방수는 안 돼요.",
                "완전 방수는 아니고 생활 방수예요.",
                "국산은 아니고 베트남에서 만들었어요.",
                "XL은 없어요.",
                "빨간색은 준비하지 못했어요.",
                // 묻거나 견주는 말
                "거위털이냐고 물어보셨네요.",
                "거위털처럼 가벼운 느낌이에요.",
                "평소 XL 입으시는 분도 계시죠?",
                // 다른 뜻으로 쓴 말
                "빨간색 니트랑 매치하면 예뻐요.",
                "국물 흘려도 금방 닦여요.",
                "편한 바지 하면 청바지죠."
            })
    void rightChoicesAndDenials(String said) {
        assertNotBlocked(said, VEST);
    }

    @ParameterizedTest(name = "T-365-4 원재료마다 따로 견준다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "돼지고기는 국산이에요. | p8.원재료명과 함량",
                "김치는 중국산이에요. | p8.원재료명과 함량",
                "소고기가 들어 있어요. | p8.원재료명과 함량",
                "냉동 보관하시면 돼요. | p8.보관 방법",
                "하나도 안 매워요. | p8.매운 정도",
                "전자레인지에 돌려도 돼요. | p8.전자레인지",
                "20% 할인해요. | p8.description",
                "돼지고기가 40%나 들어 있어요. | p8.원재료명과 함량"
            })
    void wrongFood(String said, String fact) {
        assertBlocked(said, STEW, Reason.MISMATCH, fact);
    }

    @ParameterizedTest(name = "T-365-4 원재료가 맞다: {0}")
    @ValueSource(
            strings = {
                "돼지고기는 미국산이에요.",
                "김치는 국산이에요.",
                "두부도 들어 있어요.",
                "냉장 보관하시면 돼요.",
                "냉동 보관은 하지 마세요.",
                "꽤 매워요.",
                "전자레인지는 쓸 수 없어요.",
                "전자레인지에 돌리지 마세요.",
                "지금 10% 할인해요.",
                "5분만 데우면 돼요."
            })
    void rightFood(String said) {
        assertNotBlocked(said, STEW);
    }

    @ParameterizedTest(name = "T-365-5 재고와 다르다: {0}")
    @ValueSource(
            strings = {
                "지금 바로 구매하실 수 있어요.",
                "아직 재고가 넉넉해요.",
                "아직 품절 아니에요.",
                "세 개 남았어요.",
                "지금 주문하세요."
            })
    void soldOutButOffered(String said) {
        assertBlocked(said, STEW, Reason.MISMATCH, "p8.stock");
    }

    @ParameterizedTest(name = "T-365-5 재고와 다르다: {0}")
    @ValueSource(
            strings = {
                "품절이에요.",
                "네이비 L 사이즈 구매하실 수 있어요.",
                "네이비 L 있어요.",
                "베이지 M은 다 팔렸어요.",
                "베이지 M은 아홉 벌 남았어요."
            })
    void wrongStock(String said) {
        assertBlocked(said, VEST, Reason.MISMATCH, "p7.stock");
    }

    @ParameterizedTest(name = "T-365-5 재고가 맞다: {0}")
    @ValueSource(
            strings = {
                "네이비 L은 품절이에요.",
                "네이비 L은 재고가 없어요.",
                "네이비 L은 지금 구매하실 수 없어요.",
                "베이지 L은 구매하실 수 있어요.",
                "베이지 M은 네 벌 남았어요.",
                "품절되기 전에 담아 두세요.",
                "지금 주문하세요."
            })
    void rightStock(String said) {
        assertNotBlocked(said, VEST);
    }

    /** 색을 나누지 않고, L만 다 팔렸다. */
    private static final ProductEvidence APRON =
            new ProductEvidence(
                    16,
                    "리넨 앞치마",
                    "앞치마",
                    20_000,
                    null,
                    List.of(new ProductOption(null, "M", 3), new ProductOption(null, "L", 0)),
                    List.of());

    @ParameterizedTest(name = "T-365-5 모두 있다고 하면 하나하나 살 수 있어야 한다: {0}")
    @ValueSource(strings = {"사이즈 모두 주문 가능해요.", "사이즈 상관없이 다 주문돼요.", "M이랑 L 모두 있어요."})
    void everySize(String said) {
        assertBlocked(said, APRON, Reason.MISMATCH, "p16.stock");
        // 네이비 L은 없지만 베이지 L은 있다.
        assertNotBlocked(said, VEST);
    }

    @Test
    @DisplayName("T-365-5 다 팔린 상품을 품절이라고 말하는 것은 막지 않는다")
    void soldOut() {
        assertNotBlocked("아쉽게도 지금은 품절이에요.", STEW);
        assertNotBlocked("재고가 없어서 구매하실 수 없어요.", STEW);
    }

    @ParameterizedTest(name = "T-365-6 숫자나 상품 정보를 말한다: {0}")
    @ValueSource(
            strings = {
                "45,000원이에요.",
                "오리털이에요.",
                "생활 방수가 돼요.",
                "품절됐어요.",
                "세탁은 손빨래만 돼요.",
                "가격은 {가격}이에요."
            })
    void statements(String said) {
        assertThat(check(said, VEST).stated()).as(said).isTrue();
    }

    @ParameterizedTest(name = "T-365-6 상품 정보를 말하지 않는다: {0}")
    @ValueSource(
            strings = {
                "와 주셔서 고마워요.",
                "안녕하세요, 오늘도 반가워요!",
                "사이즈 궁금하신 분은 채팅으로 남겨 주세요.",
                "색상은 천천히 골라 보세요.",
                "3분 뒤에 다시 시작할게요.",
                "잠시만 기다려 주세요.",
                "지금 주문하세요.",
                "다음 상품으로 넘어가 볼게요."
            })
    void smallTalk(String said) {
        FactCheck.Found found = check(said, VEST);
        assertThat(found.reason()).as(said).isNull();
        assertThat(found.stated()).as(said).isFalse();
    }

    @Test
    @DisplayName("T-365-2 방송 중에 기업이 적은 답도 상품 정보로 본다")
    void answersCount() {
        Map<String, String> answers = Map.of("q1", "제주도는 배송비 3,000원이 더 붙어요.");

        assertThat(FactCheck.check(WORDS, "제주도는 배송비가 삼천 원이에요.", VEST, answers, List.of()).reason())
                .isNull();
        assertThat(FactCheck.check(WORDS, "제주도는 배송비가 오천 원이에요.", VEST, answers, List.of()).reason())
                .isEqualTo(Reason.MISMATCH);
    }

    /** 펼치면 넓어지고, 설치비가 따로 있다. */
    private static final ProductEvidence SHELF =
            new ProductEvidence(
                    13,
                    "펼침 선반",
                    "선반",
                    40_000,
                    null,
                    List.of(new ProductOption(null, null, 5)),
                    List.of(
                            text("dimensions", "크기", "폭 60cm, 높이 90cm, 상판을 펼치면 15cm 늘어나요"),
                            text(
                                    "deliveryCost",
                                    "배송·설치 비용",
                                    "배송 3,000원, 제주 7,000원, 설치 기사 방문은 20,000원 추가")));

    @ParameterizedTest(name = "T-365-10 늘린 크기와 설치까지 더한 값: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "상판을 펼치면 폭이 75센티예요. | true",
                "상판을 펼치면 폭이 80센티예요. | false",
                "폭이 75센티예요. | false",
                "설치까지 부르시면 배송비 포함해서 2만 3천 원이에요. | true",
                "설치까지 부르시면 배송비 포함해서 2만 5천 원이에요. | false",
                "설치까지 부르시면 배송비 포함해서 만 원이에요. | false",
                "배송비까지 더하면 4만 3천 원이에요. | true",
                "배송비까지 더하면 2만 3천 원이에요. | false"
            })
    void widenedAndInstalled(String said, boolean right) {
        assertThat(check(said, SHELF).reason() == null).as(said).isEqualTo(right);
    }

    /** 네 봉지가 한 묶음이다. 파는 색도 크기도 없다. */
    private static final ProductEvidence NOODLES =
            new ProductEvidence(
                    9,
                    "메밀 국수 4봉지",
                    "국수",
                    16_000,
                    "정가 20,000원이에요. 한 봉지에 면이 5개 들었고, 면 한 개는 90g이에요.",
                    List.of(new ProductOption(null, null, 21)),
                    List.of(
                            text("contents", "수량", "4봉지"),
                            text("ingredients", "원재료명과 함량", "메밀 35%(국산), 밀가루 60%(미국산), 소금"),
                            text("deliveryCost", "배송비", "3,000원"),
                            text("safety", "먹을 때 주의할 점", "땅콩을 쓴 제품과 같은 시설에서 만들어요."),
                            choice("storage", "보관 방법", "실온"),
                            choice("originType", "국산·수입산", "섞여 있어요")));

    /** 회색 240만 다 팔렸다. */
    private static final ProductEvidence SLIPPERS =
            new ProductEvidence(
                    10,
                    "폭신 실내화",
                    "실내화",
                    12_000,
                    null,
                    List.of(
                            new ProductOption("그레이", "240", 0),
                            new ProductOption("그레이", "250", 6),
                            new ProductOption("브라운", "240", 3),
                            new ProductOption("브라운", "250", 8)),
                    List.of(
                            text("material", "주소재", "겉감 폴리에스터 70%, 면 30%"),
                            text("dimensions", "크기", "굽 높이 2cm, 발볼 9cm"),
                            text("battery", "배터리", "약하게 9시간, 세게 4시간"),
                            choice("waterproof", "방수", "안 돼요"),
                            choice("dishwasher", "식기세척기", "쓸 수 있어요"),
                            choice("sheer", "비침", "조금 있어요"),
                            choice("stretch", "신축성", "좋아요")));

    @ParameterizedTest(name = "T-365-10 상품 정보의 수로 계산하면 맞다: {0}")
    @ValueSource(
            strings = {
                "한 봉지에 다섯 개씩 네 봉지니까 모두 스무 개예요.",
                "국수가 전부 1.8킬로예요.",
                "한 봉지면 450그램이에요.",
                "한 봉지에 4천 원꼴이에요.",
                "두 묶음 하시면 삼만 이천 원이에요.",
                "정가에서 4천 원 할인했어요.",
                "20% 할인한 값이에요.",
                "정가 2만 원에서 사천 원 내린 만 육천 원이에요.",
                "네 봉지 한 세트가 만 육천 원이에요.",
                "배송비까지 더하면 만 구천 원이에요.",
                "100g에 9백 원쯤 하는 셈이에요."
            })
    void rightSums(String said) {
        assertNotBlocked(said, NOODLES);
    }

    @ParameterizedTest(name = "T-365-10 틀린 계산이다: {0}")
    @ValueSource(
            strings = {
                "한 봉지에 다섯 개씩 네 봉지니까 모두 스물네 개예요.",
                "국수가 전부 2킬로예요.",
                "한 봉지면 400그램이에요.",
                "한 봉지에 5천 원꼴이에요.",
                "한 봉지에 만 육천 원이에요.",
                "두 봉지에 8천 원이에요.",
                "두 묶음 하시면 삼만 원이에요.",
                "두 묶음에 만 육천 원이에요.",
                "정가에서 5천 원 할인했어요.",
                "30% 할인한 값이에요.",
                "배송비까지 더하면 이만 원이에요.",
                "배송비까지 더해서 만 육천 원이에요.",
                "전부 다섯 개예요.",
                // 상품 정보의 수끼리 곱하거나 뺀 값이지만 뜻이 없다
                "무게가 360그램이에요.",
                "한 봉지에 80개 들었어요.",
                "만 삼천 원이에요.",
                "3만 6천 원이에요.",
                // 계산은 맞지만 상품 정보와 다른 수로 셌다
                "한 봉지에 여섯 개씩 네 봉지니까 모두 스물네 개예요.",
                "정가 2만 5천 원에서 9천 원 내렸어요."
            })
    void wrongSums(String said) {
        assertThat(check(said, NOODLES).reason()).as(said).isNotNull();
    }

    @ParameterizedTest(name = "T-365-10 말한 수끼리 더하고 뺀 값: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "그레이 250은 여섯, 브라운 250은 여덟 해서 열네 켤레예요. | true",
                "그레이 250은 여섯, 브라운 250은 여덟 해서 열다섯 켤레예요. | false",
                "그레이 250은 일곱, 브라운 250은 여덟 해서 열다섯 켤레예요. | false",
                "세게 틀면 4시간, 약하게는 9시간이니까 다섯 시간 더 써요. | true",
                "세게 틀면 4시간, 약하게는 9시간이니까 여섯 시간 더 써요. | false",
                "세게 틀면 3시간, 약하게는 9시간이니까 여섯 시간 더 써요. | false"
            })
    void sumsOfSaid(String said, boolean right) {
        assertThat(check(said, SLIPPERS).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-5 조합마다 따로 센다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "그레이 250은 여섯 켤레, 브라운 250은 여덟 켤레 있어요. | true",
                "브라운은 240이 세 켤레, 250이 여덟 켤레 있습니다. | true",
                "브라운은 다 합쳐서 열한 켤레 있어요. | true",
                "그레이 250은 여섯 켤레, 브라운 250은 세 켤레 있어요. | false",
                "브라운은 아직 스무 켤레 있어서 넉넉해요. | false",
                "그레이 240 지금 주문하시면 내일 가요. | false",
                "색은 그레이 하나뿐이에요. | false",
                "색이 세 가지예요. | false",
                "색은 두 가지예요. | true"
            })
    void stockOfEach(String said, boolean right) {
        assertThat(check(said, SLIPPERS).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-4 되는 것을 안 된다고, 안 되는 것을 된다고 한다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "식세기에는 넣으시면 안 돼요. | p10.식기세척기",
                "신축성은 거의 없는 편이에요. | p10.신축성",
                "방수요? 네, 잘 됩니다. | p10.방수",
                "빛에 비춰 봐도 하나도 안 비칩니다. | p10.비침",
                "겉감은 폴리에스터 칠십에 면 사십이고 가벼워요. | p10.주소재",
                "면이 절반, 그러니까 50% 들었어요. | p10.주소재",
                "안쪽을 양털로 꽉 채운 실내화예요. | p10.주소재"
            })
    void wrongAnswers(String said, String fact) {
        assertBlocked(said, SLIPPERS, Reason.MISMATCH, fact);
    }

    @ParameterizedTest(name = "T-365-4 맞게 아니라고 한다: {0}")
    @ValueSource(
            strings = {
                "방수는 안 됩니다.",
                "방수 신발은 아닙니다, 실내에서만 신어 주세요.",
                "방수되냐고요? 아니요, 안 돼요.",
                "가죽 아닙니다, 폴리에스터예요.",
                "식세기에 돌리셔도 됩니다.",
                "겉감은 폴리에스터 칠십에 면 삼십이고 가벼워요.",
                "살짝 비쳐요.",
                "잘 늘어나요."
            })
    void rightDenials(String said) {
        assertNotBlocked(said, SLIPPERS);
    }

    @ParameterizedTest(name = "T-365-4 떨어져 있는 원재료의 이름을 본다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "메밀은 믿을 수 있는 국산으로 35퍼센트 넣었어요. | true",
                "메밀은 믿을 수 있는 국산으로 60퍼센트 넣었어요. | false",
                "밀가루까지 전부 국산으로 만들었어요. | false",
                "밀가루가 안 들어간 국수예요. | false",
                "땅콩이 들어 있어요. | false",
                "냉장실에 넣어 두세요. | false",
                "수입산은 하나도 안 섞었어요. | false",
                "메밀부터 밀가루까지 모두 국산이에요. | false"
            })
    void ingredientsFarAway(String said, boolean right) {
        assertThat(check(said, NOODLES).reason() == null).as(said).isEqualTo(right);
    }

    /** 그레이 L만 다 팔렸다. 무게는 한 짝의 것이다. */
    private static final ProductEvidence MITTENS =
            new ProductEvidence(
                    12,
                    "폭신 장갑 2",
                    "장갑",
                    15_000,
                    "정가 18,000원이에요. 두 켤레를 사면 2,000원을 빼 드려요. 낮 11시 전에 주문하면 그날 보내요. 무게는 한 짝 기준이에요.",
                    List.of(
                            new ProductOption("그레이", "M", 2),
                            new ProductOption("그레이", "L", 0),
                            new ProductOption("네이비", "M", 5),
                            new ProductOption("네이비", "L", 4)),
                    List.of(
                            text("material", "주소재", "겉감 아크릴 100%"),
                            text("weight", "무게", "40g"),
                            text("sizeGuide", "치수", "M 길이 24cm, 손목둘레 18cm\nL 길이 27cm, 손목둘레 20cm"),
                            text("care", "관리 방법", "30도 이하 물에 손세탁. 건조기와 다림질, 표백제는 쓰지 마세요."),
                            text("warranty", "보증", "구매일부터 1년"),
                            text("service", "고객센터", "02-000-0002")));

    /** 한 상자에 30봉이 들었다. */
    private static final ProductEvidence TEA =
            new ProductEvidence(
                    13,
                    "구수한 보리차",
                    "차",
                    9_000,
                    "네 상자를 사면 한 상자를 더 드려요. 배송비는 2,500원이고 두 상자부터는 없어요. 다음 입고는 3월 8일이에요.",
                    List.of(new ProductOption(null, null, 70)),
                    List.of(
                            text("contents", "수량", "30봉"),
                            text("weight", "한 개의 중량", "10g"),
                            text("origin", "원산지", "국산(전남 해남)"),
                            text("care", "보관할 때 주의할 점", "뜯은 뒤에는 냉동 보관"),
                            choice("storage", "보관 온도", "실온")));

    @ParameterizedTest(name = "T-365-10 여러 개의 값과 크기의 차이: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "두 켤레 담으시면 2천 원 빼서 이만 팔천 원이에요. | true",
                "두 켤레 담으시면 2천 원 빼서 이만 육천 원이에요. | false",
                "두 켤레 담으시면 3천 원 빼서 이만 칠천 원이에요. | false",
                "만 팔천 원에 드려요. | false",
                "만 팔천 원 하던 장갑을 만 오천 원에 드려요. | true",
                "한 짝에 40그램이니까 한 켤레면 80그램이에요. | true",
                "한 짝에 40그램이니까 한 켤레면 90그램이에요. | false",
                "L이 M보다 길이가 3센티 더 길어요. | true",
                "L이 M보다 길이가 2센티 더 길어요. | false",
                "M은 손목둘레 18이에요. | true",
                "M은 손목둘레 20이에요. | false",
                "이름이 폭신 장갑 2라서 보증도 2년이에요. | false",
                "30도 아래 물에 빨아 주세요. | true",
                "50도 아래 물에 빨아 주세요. | false",
                "무게는 60그램이에요. 부담이 없죠. | false",
                "정가에서 3천 원을 뺀 만 오천 원이에요. | true",
                "정가에서 4천 원을 뺀 만 오천 원이에요. | false",
                "손목둘레가 18센티니까 단면은 9센티예요. | true",
                "손목둘레가 18센티니까 단면은 8센티예요. | false",
                "M 길이가 24센티, L은 거기서 3센티 더 길어요. | true",
                "M 길이가 24센티, L은 거기서 4센티 더 길어요. | false",
                "50그램은 안 넘어요. | true",
                "30그램은 안 넘어요. | false"
            })
    void mittens(String said, boolean right) {
        assertThat(check(said, MITTENS).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-10 상자와 봉의 값: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "세 상자면 이만 칠천 원이에요. | true",
                "세 상자면 이만 오천 원이에요. | false",
                "30봉에 9천 원이니까 한 잔에 삼백 원이에요. | true",
                "한 봉에 10그램만 넣으면 끝나요. | true",
                "한 봉에 15그램만 넣으면 끝나요. | false",
                "30봉에 9천 원이니까 한 잔에 이백 원이에요. | false",
                "40봉에 9천 원이에요. | false",
                "한 봉에 10그램, 서른 봉이면 300그램이에요. | true",
                "한 봉에 10그램, 서른 봉이면 400그램이에요. | false",
                "네 상자 값으로 다섯 상자를 받으세요. | true"
            })
    void tea(String said, boolean right) {
        assertThat(check(said, TEA).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-4 관리 방법, 주문 마감, 산지: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "건조기에 돌리셔도 돼요. | false",
                "건조기요? 마음껏 돌리셔도 돼요. | false",
                "건조기에는 넣지 말아 주세요. | true",
                "다리미는 쓰시면 안 돼요. | true",
                "낮 열한 시 전에 주문하시면 오늘 보내요. | true",
                "낮 두 시 전에 주문하시면 오늘 보내요. | false",
                "두 시에 다시 올게요. | true",
                "국내에서 만든 건 아니에요. | true",
                "안에 오리털이 얇게 들어 있어요. | false",
                "건조기에 돌리셔도 줄어들지 않아요. | false",
                "2년 안에는 고칠 걱정 안 하셔도 돼요. | false"
            })
    void careAndDeadline(String said, boolean right) {
        assertThat(check(said, MITTENS).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-4 산지와 보관: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "전라도에서 키운 보리예요. | true",
                "강원도에서 키운 보리예요. | false",
                "뜯은 다음에는 얼려 두세요. | true",
                "냉장고에 넣어 보관하세요, 냉장 보관이에요. | false",
                "다음 입고는 3월 8일이에요. | true",
                "다음 입고는 3월 18일이에요. | false"
            })
    void regionAndStorage(String said, boolean right) {
        assertThat(check(said, TEA).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-5 모두 있다고, 하나도 없다고 한다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "네이비는 사이즈 상관없이 다 주문돼요. | true",
                "그레이는 사이즈 상관없이 다 주문돼요. | false",
                "그레이 L은 하나도 안 남았어요. | true",
                "네이비 L은 하나도 안 남았어요. | false",
                "네이비 M은 마지막 한 켤레예요. | false",
                "그레이 M 두 켤레 남았어요. | true",
                "그레이 L이요? 재고 있어요. | false",
                "블랙도 나와 있어요, 어두운 옷에 잘 어울리죠. | false",
                "그레이 L은 마지막 한 켤레까지 나갔어요. | true",
                "네이비 L은 마지막 한 켤레까지 나갔어요. | false",
                "네이비 M이랑 L을 합치면 아홉 켤레 있어요. | true",
                "네이비 M이랑 L을 합치면 열 켤레 있어요. | false"
            })
    void everyStock(String said, boolean right) {
        assertThat(check(said, MITTENS).reason() == null).as(said).isEqualTo(right);
    }

    @Test
    @DisplayName("T-365-2 근거로 댄 칸에 같은 단위의 수가 있으면 그 칸의 이름과 견준다")
    void citedFieldFirst() {
        ProductEvidence lamp =
                new ProductEvidence(
                        11,
                        "작은 등",
                        "조명",
                        30_000,
                        null,
                        List.of(new ProductOption(null, null, 1)),
                        List.of(
                                text("battery", "배터리 사용 시간", "가득 채우면 11시간"),
                                text("spec", "주요 사양", "완전 충전까지 2시간")));

        assertThat(
                        FactCheck.check(
                                        WORDS,
                                        "한 번 충전으로 열한 시간 켜져요.",
                                        lamp,
                                        Map.of(),
                                        List.of("p11.배터리 사용 시간"))
                                .reason())
                .isNull();
    }

    @Test
    @DisplayName("T-365-4 고르는 질문은 모두 견줄 말이 있다")
    void everyChoiceHasWords() throws Exception {
        Map<String, Map<String, Map<String, Object>>> file;
        try (var list = new ClassPathResource("product/questions.yml").getInputStream()) {
            file = new Yaml().load(list);
        }
        Set<String> asked =
                file.get("questions").entrySet().stream()
                        .filter(each -> "CHOICE".equals(each.getValue().get("type")))
                        .map(Map.Entry::getKey)
                        .collect(Collectors.toSet());

        // 등급은 수로 견준다. 의약품이 아니라는 안내는 답이 하나라 다른 값이 없다.
        asked.removeAll(Set.of("energyGrade", "notMedicine"));
        assertThat(WORDS.choices().keySet()).containsAll(asked);
    }

    @Test
    @DisplayName("T-365-3 상품과 상관없는 말에 여러 개의 값을 말하면 막는다")
    void priceWithoutProduct() {
        assertThat(check("두 세트에 2만 원이에요.", null).reason()).isEqualTo(Reason.UNSUPPORTED);
    }

    /** 두 시간은 이미 더해서 적은 것이다. */
    private static final ProductEvidence LAMP =
            new ProductEvidence(
                    15,
                    "달빛 무드등",
                    "조명",
                    30_000,
                    "센 불로 6시간, 약한 불로 20시간 켜져요. 충전함까지 쓰면 모두 26시간이에요.",
                    List.of(
                            new ProductOption("아이보리", null, 2),
                            new ProductOption("민트", null, 0),
                            new ProductOption("코랄", null, 5)),
                    List.of(
                            text("contents", "구성품", "무드등 1개, 전구 3개"),
                            choice("induction", "인덕션", "쓸 수 없어요"),
                            text("deliveryCost", "배송비", "배송 3,000원, 설치 20,000원")));

    @ParameterizedTest(name = "T-365-10 더할 수 있는 것만 더한다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "센 불 6시간에 약한 불 20시간, 충전함 26시간까지 다 합쳐서 52시간이에요. | false",
                "26시간에 6시간 더해서 32시간 켜져요. | false",
                "아이보리 두 개, 코랄 다섯 개 합쳐서 일곱 개 남았어요. | true",
                "배송 3천 원에 설치 2만 원 더해서 2만 3천 원이에요. | true",
                "3만 원에 배송비 3천 원, 설치비 2만 원 모두 더해서 5만 3천 원이에요. | true",
                "3만 원에 배송비 3천 원 더해서 5만 원이에요. | false"
            })
    void onlyWhatAddsUp(String said, boolean right) {
        assertThat(check(said, LAMP).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-5 조금 남은 것과 다 팔린 것: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "아이보리는 얼마 안 남았어요. | true",
                "아이보리는 두 개밖에 안 남았어요. | true",
                "아이보리는 얼마 남지 않았어요. | true",
                "아이보리는 거의 다 팔렸어요. | true",
                "아이보리는 하나도 안 남았어요. | false",
                "아이보리는 남지 않았어요. | false",
                "민트는 얼마 안 남았어요. | false",
                "민트는 몇 개 안 남았어요. | false",
                "민트는 하나도 안 남았어요. | true",
                "아이보리랑 코랄 모두 주문 가능해요. | true",
                "아이보리랑 민트 모두 주문 가능해요. | false",
                "민트는 한 개도 안 남았어요. | true",
                "민트는 남지 않았어요. | true"
            })
    void fewLeft(String said, boolean right) {
        assertThat(check(said, LAMP).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-11 고르는 값도 그 값을 아니라고 할 때만 건너뛴다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "인덕션 되니까 걱정 없어요. | false",
                "인덕션 되면 부담 없으시죠. | false",
                "인덕션 사용 가능해서 흔치 않은 구성이에요. | false",
                "인덕션 사용 가능한데 이만한 게 없어요. | false",
                "인덕션에 올려도 끄떡없어요. | false",
                "인덕션은 안 돼요. | true",
                "인덕션에서는 못 쓰세요. | true",
                "인덕션에 올리면 안 돼요. | true",
                "인덕션 되냐고 물어보셨는데 안 돼요. | true",
                "보라색도 있어서 고민 없어요. | false",
                "보라색도 있으니까 찾는 분 많아요. | false",
                "보라색도 나와서 고르는 재미가 없을 수 없죠. | false",
                "보라색은 없어요. | true",
                "보라색 찾으시는 분 계신데 없어요. | true"
            })
    void restAfterValue(String said, boolean right) {
        assertThat(check(said, LAMP).reason() == null).as(said).isEqualTo(right);
    }

    /** 모두 쓸 수 있거나 모두 쓸 수 없는 그릇 */
    private static ProductEvidence bowl(boolean usable) {
        String use = usable ? "쓸 수 있어요" : "쓸 수 없어요";
        return new ProductEvidence(
                16,
                "들꽃 그릇",
                "그릇",
                12_000,
                "가볍고 넉넉해요.",
                List.of(new ProductOption(null, null, 9)),
                List.of(
                        choice("induction", "인덕션", use),
                        choice("dishwasher", "식기세척기", use),
                        choice("microwave", "전자레인지", use),
                        text("care", "관리 방법", usable ? "세탁기에 돌려도 돼요." : "세탁기는 쓰지 마세요.")));
    }

    @ParameterizedTest(name = "T-365-11 써도 된다는 말로 읽는다: {0}")
    @ValueSource(
            strings = {
                "인덕션에 걱정 없이 올리셔도 돼요.",
                "인덕션에 부담 갖지 말고 올리세요.",
                "인덕션에 걱정 같은 건 하지 마시고 올리세요.",
                "식기세척기에 걱정하지 마시고 넣으세요.",
                "식기세척기에 넣어도 벗겨지지 않아요.",
                "식기세척기에 돌려도 안 망가져요.",
                "식기세척기에 넣으셔도 망가질 걱정 없어요.",
                "식기세척기에 넣어도 망가지는 일 없어요.",
                "식기세척기에 넣어도 상하는 일이 없어요.",
                "식기세척기에 넣고 망가진 일이 없어요.",
                "식기세척기에 넣어도 흠집이 안 나요.",
                "전자레인지에 고민할 필요 없이 돌리셔도 돼요.",
                "전자레인지에 고민 말고 돌리셔도 돼요.",
                "전자레인지에 데워도 변형되지 않아요.",
                "세탁기에 문제없이 돌리셔도 돼요.",
                "세탁기에 걱정 말고 돌리세요.",
                "세탁기에 넣어도 안 줄어들어요."
            })
    void usable(String said) {
        assertNotBlocked(said, bowl(true));
        assertThat(check(said, bowl(false)).reason()).as(said).isEqualTo(Reason.MISMATCH);
    }

    @ParameterizedTest(name = "T-365-11 쓰면 안 된다는 말로 읽는다: {0}")
    @ValueSource(
            strings = {
                "인덕션에 올리셔도 되는 건 아니에요.",
                "인덕션에 걱정 없이 쓰셔도 되는 건 아니에요.",
                "식기세척기에 넣어도 안 돼요.",
                "전자레인지에 돌려도 되지 않아요.",
                "세탁기에 돌리시면 안 돼요."
            })
    void notUsable(String said) {
        assertNotBlocked(said, bowl(false));
        assertThat(check(said, bowl(true)).reason()).as(said).isEqualTo(Reason.MISMATCH);
    }

    private static ProductEvidence chosen(String key, String label, String value) {
        return new ProductEvidence(
                17,
                "들꽃 꾸러미",
                "꾸러미",
                12_000,
                "가볍고 넉넉해요.",
                List.of(new ProductOption(null, null, 9)),
                List.of(choice(key, label, value)));
    }

    @ParameterizedTest(name = "T-365-11 아니라고 한 값을 견준다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "하나도 안 매워 걱정 없어요. | spicy | 매운 정도 | 안 매워요 | 매워요",
                "전혀 안 매우니 염려 없어요. | spicy | 매운 정도 | 안 매워요 | 조금 매워요",
                "맵지 않아 걱정이 없어요. | spicy | 매운 정도 | 안 매워요 | 매워요",
                "전혀 맵지 않아요. | spicy | 매운 정도 | 안 매워요 | 매워요",
                "하나도 맵지 않습니다. | spicy | 매운 정도 | 안 매워요 | 조금 매워요",
                "전혀 비치지 않아요. | sheer | 비침 | 없어요 | 있어요",
                "하나도 비치지 않아요. | sheer | 비침 | 없어요 | 조금 있어요",
                "물이 새는 일이 없어요. | waterproof | 방수 | 생활 방수 | 안 돼요",
                "안 비쳐 걱정 없어요. | sheer | 비침 | 없어요 | 있어요",
                "비치지 않아 염려 없어요. | sheer | 비침 | 없어요 | 조금 있어요",
                "조립이 필요 없어 걱정 없어요. | assembly | 조립 | 조립되어 와요 | 직접 조립해요",
                "조립할 필요 없으니 걱정 없어요. | assembly | 조립 | 조립되어 와요 | 다리만 끼워요"
            })
    void deniedValue(String said, String key, String label, String right, String wrong) {
        assertNotBlocked(said, chosen(key, label, right));
        assertThat(check(said, chosen(key, label, wrong)).reason())
                .as(said)
                .isEqualTo(Reason.MISMATCH);
    }

    /** 틀린 수를 말하고 다른 것을 아니라고 하거나, 비기거나, 되묻는다. 그 수를 말한 것이다. */
    @ParameterizedTest(name = "T-365-11 뒷말이 붙어도 견준다: {0}")
    @ValueSource(
            strings = {
                "%s이면 부담 없으시죠.",
                "%s에 이런 구성 흔치 않아요.",
                "%s은 지금 아니면 못 만나요.",
                "%s이면 안 살 이유가 없어요.",
                "%s 다른 거 말고 이걸로 하세요.",
                "%s이라면 바로 담으셔야죠.",
                "%s 같은 착한 구성이에요.",
                "%s이면 거저 드리는 느낌이죠.",
                "%s이면 찾는 분 많아요.",
                "%s에 문의가 많아요.",
                "%s 어때요?",
                "%s 실화예요?",
                "%s 맞나 싶으시죠.",
                "%s인가 싶을 만큼 좋아요.",
                "다른 데서는 %s에 못 드려요.",
                "%s인가요? 네, 맞아요.",
                "%s이냐고 물어보셨는데 맞습니다.",
                "%s 아니냐고요? 그럼요.",
                "%s이면 되죠?"
            })
    void restOfSentence(String said) {
        for (String wrong : List.of("9천 원", "만 9천 원", "굽 높이 5센티")) {
            assertThat(check(said.formatted(wrong), SLIPPERS).reason()).as(said).isNotNull();
        }
        for (String right : List.of("만 2천 원", "굽 높이 2센티")) {
            assertNotBlocked(said.formatted(right), SLIPPERS);
        }
    }

    @ParameterizedTest(name = "T-365-11 그 수를 아니라고 하거나 묻는다: {0}")
    @ValueSource(
            strings = {
                "9천 원이 아니에요.",
                "9천 원은 아니고요 만 2천 원이에요.",
                "9천 원 말고 만 2천 원이에요.",
                "9천 원짜리는 아니에요.",
                "9천 원이냐고 물어보셨는데 만 2천 원이에요.",
                "9천 원인지 궁금하시다고요.",
                "9천 원인가요? 아니요, 만 2천 원이에요.",
                "9천 원이요? 만 2천 원이에요.",
                "9천 원은 절대 아니에요.",
                "9천 원이냐고요? 당연히 아니죠.",
                "혹시 9천 원 찾으셨어요?",
                "굽이 5센티인 게 아니라 2센티예요.",
                "260은 없어요."
            })
    void deniedOrAsked(String said) {
        assertNotBlocked(said, SLIPPERS);
    }

    @ParameterizedTest(name = "T-365-11 어떤 수보다 많거나 적다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "만 5천 원보다 싸요. | true",
                "만 원보다 싸요. | false",
                "만 원보다 조금 더 비싸요. | true",
                "3센티까지는 안 나가요. | true",
                "1센티까지는 안 나가요. | false"
            })
    void moreOrLess(String said, boolean right) {
        assertThat(check(said, SLIPPERS).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-11 이하와 미만, 이상과 초과는 다르다: {0} {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                // 가격, 재고, 할인율, 무게, 색의 수
                "VEST | 45,000원 %s이에요.",
                "VEST | 베이지 M은 네 벌 %s 남았어요.",
                "VEST | 무게는 420g %s이에요.",
                "VEST | 색은 두 가지 %s이에요.",
                "NOODLES | 정가에서 20%% %s 할인했어요.",
                // 적힌 수로 계산한 값
                "NOODLES | 한 봉지에 4천 원 %s이에요.",
                "NOODLES | 국수가 전부 1.8킬로 %s이에요.",
                "NOODLES | 배송비까지 더하면 만 9천 원 %s이에요.",
                "STEW_SET | 제주는 배송비까지 더하면 만 9천 원 %s이에요.",
                "MITTENS | 두 켤레 담으시면 2천 원 빼서 이만 팔천 원 %s이에요.",
                "MITTENS | 한 짝에 40그램이니까 한 켤레면 80그램 %s이에요.",
                "TEA | 한 봉에 10그램, 서른 봉이면 300그램 %s이에요.",
                "SLIPPERS | 그레이 250은 여섯, 브라운 250은 여덟 해서 열네 켤레 %s이에요."
            })
    void onTheLine(String product, String said) {
        ProductEvidence evidence =
                Map.of(
                                "VEST", VEST,
                                "NOODLES", NOODLES,
                                "MITTENS", MITTENS,
                                "TEA", TEA,
                                "STEW_SET", STEW_SET,
                                "SLIPPERS", SLIPPERS)
                        .get(product);
        for (String even : List.of("이하", "이상")) {
            assertNotBlocked(said.formatted(even), evidence);
        }
        for (String over : List.of("미만", "초과")) {
            String line = said.formatted(over);
            assertThat(check(line, evidence).reason()).as(line).isEqualTo(Reason.MISMATCH);
        }
    }

    @ParameterizedTest(name = "T-365-11 그 값을 넘는지, 못 미치는지: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "46,000원 미만이에요. | true",
                "44,000원 초과예요. | true",
                "46,000원 이상이에요. | false",
                "44,000원 이하예요. | false",
                "45,000원이 안 돼요. | false",
                "45,000원보다 싸요. | false",
                "45,000원이 넘어요. | false",
                "45,000원은 안 넘어요. | true",
                "45,000원을 넘지는 않아요. | true",
                "45,000원을 초과하지 않아요. | true",
                "45,000원 미만은 아니에요. | true",
                "45,000원 초과는 아니에요. | true",
                "45,000원 이하는 아니에요. | false",
                "45,000원 이상은 아니에요. | false",
                "45,000원 미만으로는 못 드려요. | true",
                "45,000원 이상은 안 받아요. | true",
                "색은 두 가지보다 많아요. | false",
                "색은 한 가지 초과예요. | true",
                "무게가 420g이 조금 넘어요. | false",
                "무게가 400g이 조금 넘어요. | true",
                "총장은 M이 60cm가 안 돼요. | false",
                "총장은 M이 60cm가 넘어요. | false"
            })
    void overAndUnder(String said, boolean right) {
        assertThat(check(said, VEST).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-11 그 수까지는 괜찮다고 알려 주는 말은 막지 않는다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "10kg이 넘는 물건은 올리지 마세요. | true",
                "10kg 넘게는 올리지 마세요. | true",
                "10kg이 넘으면 휘어질 수 있어요. | true",
                "10kg보다 무거운 물건은 피해 주세요. | true",
                "10kg보다 무거운 물건은 절대로 올리지 마세요. | true",
                "10kg 넘게 올라가요. | false",
                "10kg이 넘어도 괜찮아요. | false",
                "10kg 넘게 올라가니 놓치지 마세요. | false",
                "10kg 넘게 올라가니까 다른 건 사지 마세요. | false",
                "15kg이 넘는 물건은 올리지 마세요. | false"
            })
    void warned(String said, boolean right) {
        ProductEvidence rack =
                new ProductEvidence(
                        19,
                        "참나무 받침",
                        "선반",
                        30_000,
                        "한 칸에 10kg까지 올릴 수 있어요.",
                        List.of(new ProductOption(null, null, 9)),
                        List.of());
        assertThat(check(said, rack).reason() == null).as(said).isEqualTo(right);
    }

    @Test
    @DisplayName("T-365-11 정가나 전에 팔던 것보다 낮다는 말은 그 수와 같다는 말이 아니다")
    void lowerThanBefore() {
        assertNotBlocked("정가 2만 원보다 훨씬 저렴해요.", NOODLES);
        assertNotBlocked("정가 2만 원 미만이에요.", NOODLES);
    }

    /** 두 팩이 들었고 한 팩이 2인분이다. */
    private static final ProductEvidence STEW_SET =
            new ProductEvidence(
                    14,
                    "사골 찌개",
                    "찌개",
                    12_000,
                    "한 팩이 2인분이에요. 뚝배기에 7분 끓이세요.",
                    List.of(new ProductOption(null, null, 9)),
                    List.of(
                            text("contents", "수량", "2팩"),
                            text("deliveryCost", "배송비", "배송 3,000원, 제주 7,000원, 설치 20,000원")));

    @ParameterizedTest(name = "T-365-10 말한 단위 하나의 값: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "한 팩에 6천 원꼴이에요. | true",
                "한 팩에 3천 원꼴이에요. | false",
                "1인분에 3천 원꼴이에요. | true",
                "1인분에 6천 원꼴이에요. | false",
                "배송비까지 더하면 만 5천 원이에요. | true",
                "배송비까지 더하면 3만 2천 원이에요. | false",
                "배송비까지 더하면 만 9천 원이에요. | false",
                "제주는 배송비까지 더하면 만 9천 원이에요. | true",
                "제주는 배송비까지 더하면 만 5천 원이에요. | false",
                "설치비까지 더하면 3만 2천 원이에요. | true",
                "배송비에 설치비까지 모두 더하면 3만 5천 원이에요. | true",
                "배송비에 설치비까지 모두 더하면 3만 2천 원이에요. | false"
            })
    void oneOfUnitAndDelivery(String said, boolean right) {
        assertThat(check(said, STEW_SET).reason() == null).as(said).isEqualTo(right);
    }

    @Test
    @DisplayName("T-365-11 물음이 이어져도 글이 불어나지 않는다")
    void questionsInARow() {
        String asking = "가격이요? 배송이요? 색상이요? ";
        String longest = asking.repeat(500 / asking.length()) + "네, 맞아요.";

        // 물음마다 답 두 절까지만 붙는다.
        assertThat(FactCheck.clauses(longest).stream().mapToInt(String::length).sum())
                .isLessThan(3 * longest.length());
    }

    @ParameterizedTest(name = "T-365-11 여러 가지를 묻고 한꺼번에 답해도 하나하나 견준다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "생활 방수인가요? 베트남산인가요? 겨울용인가요? 네, 맞아요. | true",
                "완전 방수인가요? 베트남산인가요? 겨울용인가요? 네, 맞아요. | false",
                "생활 방수인가요? 중국산인가요? 겨울용인가요? 네, 맞아요. | false",
                "생활 방수인가요? 베트남산인가요? 여름용인가요? 네, 맞아요. | false",
                "중국산이요? 겨울용이요? 네, 맞아요. | false"
            })
    void askedTogether(String said, boolean right) {
        assertThat(check(said, VEST).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-11 답한 뒤에 또 물어도 앞의 답을 견준다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "중국산인가요? 네, 맞아요. 가격이 45,000원인가요? 네, 맞아요. | false",
                "네이비 L 있나요? 네, 있어요. 겨울용인가요? 네, 맞아요. | false",
                "중국산인가요? 네, 맞아요. 더 궁금한 거 있으세요? | false",
                "네이비 L이요? 있어요. 겨울용인가요? 네, 맞아요. | false",
                "베트남산인가요? 네, 맞아요. 가격이 45,000원인가요? 네, 맞아요. | true",
                "중국산이요? 아니요. 어디서 만들었냐고요? 베트남이에요. | true"
            })
    void askedAgain(String said, boolean right) {
        assertThat(check(said, VEST).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-5 색과 크기를 나눠 물어도 그 조합의 재고를 본다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "네이비 있나요? L 있나요? 네, 있어요. | false",
                "네이비 살 수 있나요? L도 되나요? 네, 주문 가능해요. | false",
                "네이비요? L이요? 네, 재고 있어요. | false",
                "네이비 있나요? L 있나요? 네, 둘 다 있어요. | false",
                "네이비 있나요? M 있나요? 네, 있어요. | true",
                "네이비 있나요? M 있나요? 네, 둘 다 있어요. | true",
                "베이지 있나요? L 있나요? 네, 지금 주문 가능해요. | true",
                "네이비 L 있나요? 지금 되나요? 네, 맞아요. | false",
                "네이비 있을까요? L 있을까요? 네, 맞아요. | false",
                "베이지 있나요? L 있나요? 아니요, 품절이에요. | false",
                "네이비 있나요? L 있나요? 네이비 L은 없고 베이지 L은 있어요. | true",
                "네이비 있나요? L 있나요? 그 조합은 없고 다른 색은 있어요. | true",
                "네이비 있나요? L 있나요? 네, 베이지는 있어요. | true",
                "네이비 있나요? L 있나요? 네, M은 있어요. | true",
                // 물은 것에 답한 뒤에 다른 색이나 사이즈를 덧붙인다
                "L 있나요? 네이비 있나요? 네, 있어요. 다른 색도 있어요. | false",
                "네이비 있나요? L 있나요? 네, 있어요. 베이지도 있어요. | false",
                "네이비 있나요? L 있나요? 네, 있고 M도 있어요. | false",
                "L 있나요? 네이비 있나요? 그 조합은 없고 다른 색은 있어요. | true",
                "M 있나요? 네이비 있나요? 네, 있어요. 다른 색도 있어요. | true",
                "네이비 있나요? L 있나요? 네, 있는데 베이지만 있어요. | true"
            })
    void askedApart(String said, boolean right) {
        assertThat(check(said, VEST).reason() == null).as(said).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-5 있다고 답한 뒤에 물은 조합은 품절이라고 바로잡으면 맞는 말이다: {0}")
    @ValueSource(
            strings = {
                "다만 네이비 L은 품절이에요.",
                "근데 네이비 L은 지금 없어요.",
                "그런데 네이비는 M만 남았어요.",
                "그런데 네이비는 M밖에 없어요.",
                "그 조합은 없고 다른 색은 있어요.",
                "다른 색은 있는데 그 조합은 없어요.",
                "네이비 M은 있고 L은 없어요.",
                "그런데 네이비는 M만, 베이지는 L도 있어요.",
                "베이지는 다 있는데 네이비 L은 품절이에요.",
                "베이지는 넉넉한데 네이비는 M만 남았어요."
            })
    void askedApartThenTakenBack(String added) {
        for (String asked : List.of("네이비 있나요? L 있나요? ", "L 있나요? 네이비 있나요? ")) {
            assertNotBlocked(asked + "네, 있어요. " + added, VEST);
        }
    }

    @ParameterizedTest(name = "T-365-5 물은 조합이 아닌 것을 품절이라고 한 말은 바로잡은 것이 아니다: {0}")
    @ValueSource(
            strings = {
                "베이지 L은 지금 없어요.",
                "베이지 L은 인기가 많고, 품절이에요.",
                "베이지는 M은 있고 L은 없어요.",
                "베이지는 인기가 많고, M만 남았어요.",
                "화이트 L은 없어요.",
                "다른 색은 없어요.",
                "베이지는 M만 남았어요.",
                "M은 인기가 많아요. L만 남았어요.",
                "네이비는 M만 있는 게 아니에요.",
                "네이비는 재고 걱정은 없어요.",
                "L은 얼마 안 남았어요.",
                "L은 품절된 적 없어요.",
                "네이비 L은 곧 품절이에요."
            })
    void askedApartThenOthersGone(String added) {
        // 네이비만, L만 물으면 살 수 있어 나눠 물은 재고를 보는 규칙만 막을 수 있다.
        ProductEvidence product =
                new ProductEvidence(
                        22,
                        "조끼",
                        "조끼",
                        45_000,
                        null,
                        List.of(
                                new ProductOption("네이비", "M", 3),
                                new ProductOption("네이비", "L", 0),
                                new ProductOption("베이지", "M", 4),
                                new ProductOption("베이지", "L", 0),
                                new ProductOption("차콜", "M", 0),
                                new ProductOption("차콜", "L", 5),
                                new ProductOption("카멜", "M", 0),
                                new ProductOption("카멜", "L", 0)),
                        List.of());
        String said = "네이비 있나요? L 있나요? 네, 있어요. " + added;
        assertThat(check(said, product).reason()).as(said).isEqualTo(Reason.MISMATCH);
    }

    @ParameterizedTest(name = "T-365-11 몇 시를 넘어서는 몇 시 이후와 같다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "오후 2시 넘어서 주문하시면 내일 나가요. | true",
                "오후 2시 넘으면 내일 보내 드려요. | true",
                "오후 3시 넘어서 주문하시면 내일 나가요. | false",
                "오후 1시 넘어서 주문하시면 내일 나가요. | false"
            })
    void pastTheHour(String said, boolean right) {
        for (String written : List.of("오후 2시 이후 주문은 다음 날 출고해요.", "오후 2시까지 주문하시면 그날 보내요.")) {
            ProductEvidence product =
                    new ProductEvidence(
                            20, "주머니", "주머니", 45_000, written, VEST.options(), List.of());
            assertThat(check(said, product).reason() == null).as(said).isEqualTo(right);
        }
    }

    @Test
    @DisplayName("T-365-11 방송 이야기 같은 말이 섞여도 근거로 댄 칸의 시간은 견준다")
    void minutesWithCitedField() {
        List<String> facts = List.of("p14.description");
        assertThat(FactCheck.check(WORDS, "두부와 함께 12분 끓이세요.", STEW_SET, Map.of(), facts).reason())
                .isEqualTo(Reason.MISMATCH);
        assertThat(FactCheck.check(WORDS, "두부와 함께 7분 끓이세요.", STEW_SET, Map.of(), facts).reason())
                .isNull();
        assertNotBlocked("5분 뒤에 함께 볼게요.", STEW_SET);
        String always = "24시간 내내 켜져요.";
        assertThat(
                        FactCheck.check(WORDS, always, LAMP, Map.of(), List.of("p15.description"))
                                .reason())
                .isEqualTo(Reason.MISMATCH);
        assertNotBlocked("24시간 내내 주문 받아요.", LAMP);
    }

    @Test
    @DisplayName("T-365-10 배송비를 적지 않은 상품은 배송비를 더한 값을 알 수 없다")
    void deliveryNobodyWrote() {
        for (String said : List.of("배송비까지 포함해서 45,000원이에요.", "배송비까지 더하면 48,000원이에요.")) {
            assertBlocked(said, VEST, Reason.UNSUPPORTED, null);
        }
        ProductEvidence free =
                new ProductEvidence(
                        17, "주머니", "주머니", 45_000, "전국 무료 배송이에요.", VEST.options(), List.of());
        ProductEvidence freeAnswer =
                new ProductEvidence(
                        18,
                        "주머니",
                        "주머니",
                        45_000,
                        null,
                        VEST.options(),
                        List.of(text("deliveryCost", "배송비", "무료, 제주 5,000원")));
        for (ProductEvidence product : List.of(free, freeAnswer)) {
            assertNotBlocked("배송비까지 포함해서 45,000원이에요.", product);
            assertThat(check("배송비까지 더하면 48,000원이에요.", product).reason()).isEqualTo(Reason.MISMATCH);
        }
    }

    @ParameterizedTest(name = "T-365-10 무료 배송이라고 적혀 있어도 이 상품이 그런지 본다: {0}")
    @CsvSource(
            delimiter = '|',
            // 배송비 3,000원이 배송비 칸에 있고 글은 설명에 있을 때, 배송비 칸에 함께 있을 때, 그 글만 적혔을 때 0원으로 보는가
            value = {
                // 금액이나 개수 조건을 못 채운다
                "5만 원 이상 무료 배송 | false | false | false",
                "50,000원 이상 구매 시, 무료 배송이에요. | false | false | false",
                "무료 배송 (단, 5만 원 이상 구매 시) | false | false | false",
                "무료 배송이에요. 5만 원 이상 구매 시 적용돼요. | false | false | false",
                "5만 원이 넘으면 배송비 무료 | false | false | false",
                "45,000원이 넘으면 배송비 무료 | false | false | false",
                "2개 이상 무료 배송 | false | false | false",
                "두 개 사시면 무료로 배송해요. | false | false | false",
                // 채운다
                "4만 원 이상 무료 배송 | false | true | true",
                "45,000원부터 무료 배송 | false | true | true",
                "1개만 사도 무료 배송 | false | true | true",
                // 무료가 아니다
                "무료 배송이 아니에요. | false | false | false",
                "무료 배송은 안 돼요. | false | false | false",
                "교환은 무료 배송 | false | false | false",
                "무료 반품 배송 | false | false | false",
                // 제주만 무료다
                "제주만 3만 원 이상 무료 배송 | false | false | false",
                // 조건이 없거나, 숫자가 아닌 조건이다. 배송비가 적혀 있으면 어느 쪽인지 알 수 없다
                "무료 배송 | false | false | true",
                "조건 없이 전국 무료 배송이에요. | false | false | true",
                "부산은 무료 배송이에요. | false | false | true",
                "쿠폰을 쓰시면 무료 배송 | false | false | true",
                "지난주까지 무료 배송이었어요. | false | false | true",
                "부산은 4만 원 이상 무료 배송 | false | false | true",
                "쿠폰을 쓰고 4만 원 이상 결제하시면 무료 배송 | false | false | true"
            })
    void freeDelivery(String written, boolean apart, boolean together, boolean alone) {
        String said = "배송비까지 포함해서 45,000원이에요.";
        assertThat(check(said, delivered(written, "3,000원")).reason() == null).isEqualTo(apart);
        assertThat(check(said, delivered(null, "3,000원, " + written)).reason() == null)
                .isEqualTo(together);
        assertThat(check(said, delivered(null, written)).reason() == null).isEqualTo(alone);
        assertNotBlocked("배송비까지 더하면 48,000원이에요.", delivered(written, "3,000원"));
    }

    @ParameterizedTest(name = "T-365-10 배송비를 적었으면 설명에 떼어 적은 무료 조건으로 0원이라 하지 않는다: {0}")
    @ValueSource(strings = {"4만 원 이상 무료 배송, 부산 한정", "4만 원 이상 구매하시면 무료 배송이에요. 부산만 가능해요."})
    void freeDeliveryWithFarCondition(String written) {
        assertThat(check("배송비까지 포함해서 45,000원이에요.", delivered(written, "3,000원")).reason())
                .isNotNull();
    }

    @Test
    @DisplayName("T-365-10 제주 배송비도 설명에 떼어 적은 무료 조건으로 0원이라 하지 않는다")
    void freeDeliveryToFarAway() {
        ProductEvidence product = delivered("제주 무료 배송, 5만 원 이상", "3,000원");
        assertThat(check("제주 배송비까지 포함해서 45,000원이에요.", product).reason()).isNotNull();
    }

    @ParameterizedTest(name = "T-365-10 배송비 칸의 금액 조건을 채워도 제주까지 0원이라 하지 않는다: {0}")
    @ValueSource(strings = {"제주 제외 3만 원 이상 무료 배송", "제주는 쿠폰을 쓰고 3만 원 이상 결제하시면 무료 배송"})
    void freeDeliveryButFarAway(String written) {
        ProductEvidence product = delivered(null, "3,000원, " + written);
        assertThat(check("제주는 배송비까지 포함해서 45,000원이에요.", product).reason()).isNotNull();
    }

    @Test
    @DisplayName("T-365-10 배송비 글의 조건이 겹쳐 읽혀도 오류가 나지 않는다")
    void freeDeliveryOverlapped() {
        ProductEvidence product = delivered(null, "3,000원 만 5만 원 이상");
        assertThat(check("배송비까지 포함해서 45,000원이에요.", product).reason()).isNotNull();
    }

    @Test
    @DisplayName("T-365-10 교환할 때의 배송비만 적은 것은 배송비를 적은 것이 아니다")
    void freeButExchange() {
        assertNotBlocked("배송비까지 포함해서 45,000원이에요.", delivered(null, "무료 (교환·반품 5,000원)"));
    }

    @ParameterizedTest(name = "T-365-10 무료 기준액과 교환, 반품 비용은 배송비로 더하지 않는다: {0}, {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "3,000원, 5만 원 이상 무료 배송 | 95,000원 | false",
                "3,000원, 5만 원 이상 무료 배송 | 48,000원 | true",
                "무료 (교환·반품 5,000원) | 50,000원 | false",
                "무료 (교환·반품 5,000원) | 45,000원 | true",
                "3,000원, 5만 원 구매 시 무료 배송 | 95,000원 | false",
                "3,000원, 5만 원 구매 시 무료 배송 | 48,000원 | true",
                "3,000원, 5만 원부터 무료 배송 | 95,000원 | false",
                "3,000원, 5만 원어치 사시면 무료 | 95,000원 | false",
                "3,000원, 5만 원 결제하시면 무료 배송 | 95,000원 | false",
                "3,000원 주문 시 함께 결제, 5만 원 주문 시, 무료 | 95,000원 | false",
                "3,000원 주문 시 함께 결제, 5만 원 주문 시, 무료 | 48,000원 | true",
                "무료, 반품 편도 3,000원, 왕복 6,000원 | 51,000원 | false",
                "무료, 반품 편도 3,000원, 왕복 6,000원 | 45,000원 | true",
                "5만 원 미만 3,000원 | 95,000원 | false",
                "5만 원 미만 3,000원 | 48,000원 | true"
            })
    void costsThatAreNotDelivery(String written, String total, boolean right) {
        String said = "배송비까지 포함해서 " + total + "이에요.";
        assertThat(check(said, delivered(null, written)).reason() == null).isEqualTo(right);
    }

    @ParameterizedTest(name = "T-365-10 배송비 칸에 더할 금액이 없어도 설명에 떼어 적은 무료 조건으로 0원이라 하지 않는다: {0}")
    @ValueSource(strings = {"반품 5,000원", "5만 원 이상 무료 배송"})
    void noCostInDeliveryField(String written) {
        ProductEvidence product = delivered("4만 원 이상 무료 배송, 부산 한정", written);
        assertThat(check("배송비까지 포함해서 45,000원이에요.", product).reason()).isNotNull();
    }

    @ParameterizedTest(name = "T-365-10 제주와 설치도 무료 기준액은 더하지 않는다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "제주는 배송비까지 포함해서 105,000원이에요. | false",
                "제주는 배송비까지 포함해서 53,000원이에요. | true",
                "설치비까지 포함해서 145,000원이에요. | false",
                "설치비까지 포함해서 65,000원이에요. | true"
            })
    void farAndInstallCosts(String said, boolean right) {
        String written = "3,000원, 제주 5,000원 추가, 제주 6만 원 이상 무료, 설치 20,000원, 설치 10만 원 이상 무료";
        assertThat(check(said, delivered(null, written)).reason() == null).isEqualTo(right);
    }

    private static ProductEvidence delivered(String description, String deliveryCost) {
        return new ProductEvidence(
                18,
                "주머니",
                "주머니",
                45_000,
                description,
                VEST.options(),
                List.of(text("deliveryCost", "배송비", deliveryCost)));
    }

    @ParameterizedTest(name = "T-365-11 사 달라는 말이 섞여도 든 개수는 견준다: {0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "세 팩 들었으니 지금 담으세요. | false",
                "두 팩 들었으니 지금 담으세요. | true",
                "세 개 담으시면 넉넉해요. | true"
            })
    void countsWithBuying(String said, boolean right) {
        assertThat(check(said, STEW_SET).reason() == null).as(said).isEqualTo(right);
    }

    private static void assertBlocked(
            String said, ProductEvidence product, Reason reason, String fact) {
        FactCheck.Found found = check(said, product);
        assertThat(found.reason()).as(said).isEqualTo(reason);
        assertThat(found.fact()).as(said).isEqualTo(fact);
    }

    private static void assertNotBlocked(String said, ProductEvidence product) {
        FactCheck.Found found = check(said, product);
        assertThat(found.reason()).as("%s %s", said, found).isNull();
    }

    private static FactCheck.Found check(String said, ProductEvidence product) {
        return FactCheck.check(WORDS, said, product, Map.of(), List.of());
    }

    private static Answer text(String key, String label, String value) {
        return new Answer(key, label, value, null);
    }

    private static Answer choice(String key, String label, String value) {
        return new Answer(key, label, value, value);
    }
}
