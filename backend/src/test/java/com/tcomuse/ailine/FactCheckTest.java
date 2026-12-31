package com.tcomuse.ailine;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductEvidence.Answer;
import com.tcomuse.product.ProductOption;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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

        assertThat(FactCheck.check(WORDS, "제주도는 배송비가 삼천 원이에요.", VEST, answers).reason()).isNull();
        assertThat(FactCheck.check(WORDS, "제주도는 배송비가 오천 원이에요.", VEST, answers).reason())
                .isEqualTo(Reason.MISMATCH);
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
        return FactCheck.check(WORDS, said, product, Map.of());
    }

    private static Answer text(String key, String label, String value) {
        return new Answer(key, label, value, null);
    }

    private static Answer choice(String key, String label, String value) {
        return new Answer(key, label, value, value);
    }
}
