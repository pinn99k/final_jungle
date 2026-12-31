package com.tcomuse.search;

import com.tcomuse.search.Understood.ColorWords;
import com.tcomuse.search.Understood.Specs;
import com.tcomuse.search.Word.Meaning;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 손님의 문장을 사전의 말로 자른다.
 *
 * <p>붙여 쓴 문장도 알아듣게 띄어쓰기를 없앤 뒤, 모르는 글자가 가장 적게 남도록 자른다. 긴 말부터 떼면 "강아지옷걸이"가 "강아지옷"과 모르는 말 "걸이"가 된다.
 */
final class SentenceParser {

    private static final int LONGEST_WORD = 12;
    // 모르는 글자 하나를 남기느니 말을 여러 개로 나누는 쪽을 고른다.
    private static final int UNKNOWN_COST = 100;
    private static final int PIECE_COST = 1;

    private static final Set<String> PARTICLES = words("은 는 이 가 을 를 의 도 로 으로 에 과 와 랑 이랑 만 요 용 색 고");
    // "빨간색도 검정도 말고"에서 앞의 말까지 함께 뺀다.
    private static final Set<String> JOINERS = words("도 과 와 랑 이랑 하고 이나 나");

    /** 앞의 말을 빼 달라는 말. '_'에서만 띄어 쓸 수 있다. 가격과 무게 뒤에서도 같은 말을 본다({@link Price#NOT}). */
    static final Set<String> NEGATIONS =
            words(
                    "말고 말고는 말고는_다 말고_다른 말고_다 말구 빼 빼고 빼고는 빼고_다른 빼고_다 빼줘 빼주세요 제외 제외하고 제외한 제외해줘"
                            + " 아닌 아닌데 아니고 아니라 아니었으면 만_아니면 아니면_좋겠어 아니면_돼 아니면_돼요 아니면_됩니다 아니면_괜찮아 아니면_괜찮아요 아니면_다"
                            + " 없는 없이 없으면_좋겠어 없으면_좋겠어요 없으면_좋겠다 없으면_좋겠네요 없으면_좋겠는데 없으면_좋겠습니다 없었으면 없음 않은 않고 않게"
                            + " 안_되는 안_돼는 안_되는데 안_되고 안_되 안_되요 안_돼 안_돼요 안_됨 안_된다 안_됩니다"
                            + " 싫어 싫어해 싫어해서 싫어하는 싫고 싫은 싫은데 싫다 싫음 싫습니다 싫지만"
                            + " 별로야 별로예요 별로에요 별로고 별로라 별로라서 별로임 별로인데 은_별로 는_별로 필요_없는 필요_없어 필요_없고 필요_없음"
                            + " 안_좋아해 안_좋아해서 안_좋아하는 안_원해 좋아하지_않아 좋아하지_않는 원하지_않아 원하지_않는"
                            + " 안_사 안_사요 못_사 못_사요 안_입어 안_신어 안_써요 보여주지_마 보여주지_마세요 보여주지_말고"
                            + " 안_들어간 안_들어가는 안_들어있는 안_들은 안_넣은 안_달린"
                            + " 못_먹는 못_먹어 못_먹어서 못_먹고 안_먹는 안_먹어 안_먹고");

    // "모자 없는 검은 패딩"처럼 바로 앞의 것만 없다는 말이다. "겨울용 모자 없는"의 "겨울용"은 모자를 꾸미지 않는다.
    private static final Set<String> WITHOUT =
            words(
                    "없는 없이 없으면좋겠어 없으면좋겠어요 없으면좋겠다 없으면좋겠네요 없으면좋겠는데 없으면좋겠습니다 없었으면 없음 안되는 안돼는 안들어간 안들어가는 안들어있는 안들은 안넣은 안달린"
                            + " 못먹는 못먹어 못먹어서 못먹고 안먹는 안먹어 안먹고");

    /**
     * 뒤에 아니라는 말이 또 오면 원한다는 말이 된다. "방수 안 되는 거 말고", "흰색 아니면 싫어"
     *
     * <p>'아니면', '아님', '없으면', '안 되면'은 혼자서는 빼 달라는 말이 아니다. "흰색 아니면 검은색", "검은색 없으면 흰색"은 둘 다 찾는다.
     */
    static final Set<String> UNLESS =
            words(
                    "아닌 없는 없으면 않은 안_되는 안_돼는 안_되면 안_들어간 안_들어가는 안_들어있는 안_들은 안_넣은 안_달린"
                            + " 아니면 아니면_다 아님 말고는 말고는_다 말고_다른 말고_다 빼고는 빼고_다른 빼고_다");

    /** 앞의 색이나 태그가 있어도 되고 없어도 된다. */
    private static final Set<String> EITHER_WAY =
            words("아니어도 아니여도 아녀도 아니라도 아니더라도 없어도 없더라도 안_돼도 안_되도 안_되어도 안_되더라도");

    /** 재료가 없다는 말. 앞에 {@link Allergen}이 있을 때만 이렇게 읽는다. */
    private static final Set<String> LACKS =
            words(
                    "들어있지_않은 들어있지_않는 들어가지_않은 들어가지_않는 포함되지_않은 넣지_않은 함유되지_않은 함유하지_않은 사용하지_않은 쓰지_않은 첨가하지_않은 안_든 안_된 안_쓴 뺀 무첨가 미포함 미함유 불포함");

    /** 먹으면 안 된다는 말. 앞에 재료가 있을 때만 이렇게 읽는다. "꽃가루 알레르기 마스크"는 먹는 이야기가 아니다. */
    private static final Set<String> CANNOT_EAT =
            Stream.concat(
                            Stream.concat(Allergen.ALLERGY.stream(), Stream.of("두드러기"))
                                    .flatMap(SentenceParser::withEndings),
                            words(
                                    "못_드시는 못_드셔 못_드셔서 못_드세요 못_드십니다 못_먹습니다 못_먹음 못_먹는데 못_먹으니 못_먹거든 못_먹거든요 못_먹네요"
                                            + " 먹지_못하는 먹지_못해 먹지_못해서 먹지_못해요 먹지_못합니다 먹지_않는 먹지_않아 먹지_않아요 안_드시는 안_드세요"
                                            + " 피하는 피하고 피해야 피해야_해요 피해야_해서 피해야_하는 피해야_돼요 피해서 피해_주세요"
                                            + " 안_맞는 안_맞아 안_맞아요 안_맞아서 조심 조심하는 조심해야 조심해야_해요"
                                            + " 금지 민감해 민감해요 민감해서")
                                    .stream())
                    .collect(Collectors.toUnmodifiableSet());

    private static final Set<String> MUST_NOT_EAT = squeezed(CANNOT_EAT);
    private static final Set<String> MUST_NOT =
            Stream.concat(MUST_NOT_EAT.stream(), LACKS.stream().map(SentenceParser::squeeze))
                    .collect(Collectors.toUnmodifiableSet());

    /** 띄어쓰기를 없앤 모양마다, 띄어 쓸 수 있는 자리 */
    private static final Map<String, Integer> NOT_WANTED =
            Stream.of(NEGATIONS, EITHER_WAY, LACKS, CANNOT_EAT)
                    .flatMap(Set::stream)
                    .collect(
                            Collectors.toUnmodifiableMap(
                                    SentenceParser::squeeze, word -> word.indexOf('_')));

    private static final Set<String> CANCELS = squeezed(UNLESS);
    private static final Set<String> EITHER = squeezed(EITHER_WAY);

    /** "매운 건 싫어", "검은 게 싫어"의 "건"과 "게". 아니라는 말 앞에서만 버린다. "냉동 게 말고"처럼 ㄴ 받침 뒤가 아니면 먹는 게다. */
    private static final String THINGS = "건게걸";

    /** "매운 거 안 먹어요"의 앞말. "사료 안 먹는 강아지 간식"은 사료를 빼 달라는 말이 아니다. */
    private static final Pattern THING_BEFORE = Pattern.compile(".*[거것건걸][은는]?");

    /** "딱딱한 사료 못 먹는 강아지 사료"는 사료를 빼 달라는 말이 아니다. "땅콩 못 먹는 아이 과자"는 땅콩을 뺀다. */
    private static final Pattern MEAL_BEFORE = Pattern.compile(".*(?:사료|밥|분유|이유식)[을를은는도]?잘?");

    /** 아니라는 말과 그 앞의 말 사이에 끼는 말. "견과류 들어간 거 말고", "검은색 다 빼고" */
    private static final Set<String> HAVING =
            words("들어간 들어 들어가는 들어가면 있으면 먹으면 마시면 든 섞인 포함된 함유된 함유 성분 성분이 성분은 달린 된 소재 재질 다 모두 전부");

    /** 앞의 말이 재료라는 말. "견과류 말고 과자"와 달리 "견과류 들어간 거 말고 과자"는 재료에서도 뺀다. */
    private static final Set<String> INSIDE =
            words("들어간 들어 들어가는 들어가면 있으면 먹으면 마시면 든 섞인 포함된 함유된 함유 성분 성분이 성분은");

    /** 다른 음식 앞에서는 재료를 빼 달라는 말. "견과류 빼고 과자", "우유 안 돼요 빵". "견과류 말고 과자"는 견과류를 찾지 않는다는 말일 뿐이다. */
    private static final Pattern LEAVES_OUT = Pattern.compile("(?!말|만?아니|아닌).*");

    /** 모르는 말이지만 앞의 말을 싫다고 한 것일 수 있다. 없는 셈 치면 싫다는 것을 맞는 것으로 보여 준다. */
    private static final Pattern MAYBE_NOT =
            Pattern.compile("(?:않|아니|싫(?!증)|없(?:고|게|기|길|어야)|노노).*|no|.*지(?:마|말)(?:요|세요|고|아.*)?");

    /** "롱 블랙 패딩"처럼 종류와 떨어져 있어도 길이를 말한 것이다. */
    private static final Set<String> LENGTHS = words("롱 긴 숏 짧은");

    /** 바로 뒤의 색이나 태그가 아니라는 말이다. "인조 가죽"은 가죽이 아니다. */
    private static final Set<String> NOT_REAL = words("인조 합성 모조 가짜 페이크 이미테이션");

    private static final String LEATHER = "가죽";

    /** 가죽 앞에서만 그렇다. "비건 저자극 크림"은 저자극이 맞다. */
    private static final Set<String> NOT_LEATHER = words("비건 에코 신세틱 레자 우레탄 폴리우레탄 pu");

    /** 한 글자여도 뒤의 말을 다른 말로 바꾸지 않는다. "돌 침대"와 달리 "새 가방"은 가방이다. */
    private static final Set<String> PLAIN_LETTERS = words("새 헌 첫 내 네 제 그 저 큰 싼 핫 딸 형 애");

    /** "미국산"은 국산이 아니다. 띄어 쓴 낱말의 첫머리에 있을 때만 믿는다. */
    private static final String HOMEGROWN = "국산";

    private static final Pattern PLACE_OF_ORIGIN = Pattern.compile("[가-힣]{2,}산");

    // 여기서 말이 한 번 끊긴다. "검은 거 찾는데 패딩 말고"의 "검은"은 패딩을 꾸미지 않는다.
    private static final Set<String> CLAUSE_ENDS =
            words(
                    "거 것 인데 이고 찾는데 찾아요 찾아줘 찾아주세요 찾습니다 찾고있어요 추천 추천해 추천해줘 추천해주세요 추천좀 보여줘 보여주세요"
                            + " 알려줘 알려주세요 주세요 해주세요 사고싶어 사고싶어요 구해요 구합니다 원해요 필요해 필요해요 제품 상품 물건");

    /** 앞말과 찾는 종류를 잇는 말. "전자레인지용 그릇", "전자레인지 되는 그릇" */
    private static final Set<String> LINKS = words("용 되는 가능한");

    private static final Set<String> ROOMS = words("거실 침실 부엌 주방 욕실 현관 베란다");

    /** 찾는 데 쓰지 않는 말. 한 글자는 알아들은 말 바로 뒤에서만 버린다. */
    private static final Set<String> FILLERS =
            words(
                    "은 는 이 가 을 를 의 도 로 에 과 와 랑 만 요 용 색 고 한 할 볼 갈 들 멜 찰 탈 살 때 날 거 것 좀 더 꼭 막 잘 또"
                            + " 으로 에서 에게 이랑 하고 인데 이고 이면 이나 이든 라서 해서 하는 하기 하게 할때 하면서"
                            + " 너무 아주 매우 정말 진짜 많이 조금 약간 제일 가장 별로 그냥 적당히 적당한 다른 다른색 색깔 색상"
                            + " 좋은 좋을 좋고 괜찮은 예쁜 이쁜 예쁘고 멋진 멋있는 단정한 단정해 깔끔한 세련된 보이는 어울리는"
                            + " 입을 입는 입고 입기 입을만한 신을 신는 신고 신기 들고 들기 멜 메는 덮을 덮는 덮고 바를 바르는 쓸 쓰는"
                            + " 쓰기 앉을 앉는 먹을 먹는 마실 마시는 담을 담아 담는 걸칠 껴입을 끼는 낄 볼때 할만한 만한 갈때 올때"
                            + " 수있는 수있게 되는 되고 가능한 있는 있게 있을까 있을까요 있나요 있어요 있어 있나 없나요 살수있는 가서 가기 갈만한 다닐 다니는"
                            + " 찾아요 찾아줘 찾아주세요 찾습니다 찾는데 찾고있어요 추천 추천해 추천해줘 추천해주세요 추천좀 보여줘 보여주세요 사이즈"
                            + " 알려줘 알려주세요 주세요 해주세요 사고싶어 사고싶어요 살만한 살래 살까 사려고 사줘 구해요 구합니다 원해요 필요해"
                            + " 필요해요 하나 제품 상품 물건 종류 스타일 느낌 느낌의 같은 같이 정도 정도의 짜리 쯤 안에 위에 밖에 속에 요즘"
                            + " 아침 아침에 저녁 저녁에 낮에 밤에 주말 주말에 오늘 내일 예산 예산은 좋아하는 좋아할 좋아해서"
                            + " 줄 둘 발 먹일 놓을 놓고 듣기 듣는 들을 드실 드리는"
                            + " 거실에 침실에 방에 "
                            + String.join(" ", ROOMS)
                            + " 친구 저는 제가 나는 내가 우리 라이브 방송 유튜브 유튜버 파는 판매 판매하는 인기 인기있는"
                            + " 아니면 없으면 안되면 돼 돼요 좋아 괜찮아 좋겠어 좋겠다"
                            + " 그중 그중에 그중에서 이중에 이중에서 여기서 거기서");

    /** 따로도 팔지만 다른 종류 앞에서는 재료, 모양, 기능을 꾸미는 말. "거즈 이불"은 거즈에 쓰는 이불이 아니라서, 거기서는 모르는 말로 둔다. */
    private static final Set<String> MATERIALS =
            words("원단 거즈 튜브 파일 숯 클레이 점토 꿀 콜라겐 비오틴 미네랄 칼슘 아연 철분 효소 마이크 라디오");

    private static final String FOOD = "식품";

    /** 재료를 적어 파는 분야. */
    private static final Set<String> WITH_INGREDIENTS = words(FOOD + " 건강 뷰티 반려동물");

    static final String ATTACHED = "달린";

    /** 분야를 가리지 않는다. 침대나 샴푸도 강아지에게 쓴다. */
    private static final Set<String> FOR_PETS = words("강아지용 고양이용");

    /** 잘라 낸 조각. {@code words}가 비어 있고 {@code unknown}이 아니면 찾는 데 쓰지 않는 말이다. */
    private record Piece(
            int start, int end, String text, List<Word> words, boolean unknown, boolean negation) {

        boolean has(Meaning meaning) {
            return words.stream().anyMatch(word -> word.meaning() == meaning);
        }

        /** 찾는 데 쓰지 않는 말로 바꾼 것 */
        Piece skipped() {
            return new Piece(start, end, text, List.of(), false, false);
        }

        /** 색이나 태그. 종류도 뜻하는 말이면 뺄 때는 색이나 태그로 본다. */
        boolean isModifier() {
            return !words.isEmpty()
                    && words.stream().anyMatch(word -> word.meaning() != Meaning.KIND);
        }

        List<Word> kinds() {
            return words.stream().filter(word -> word.meaning() == Meaning.KIND).toList();
        }

        /** 다른 조각이 가리키는 종류가 이 종류 안에 있다. "가방"은 "백팩"을 품는다. */
        boolean covers(Piece other) {
            return kinds().stream()
                    .anyMatch(mine ->
                            other.kinds().stream().anyMatch(theirs -> covers(mine, theirs)));
        }

        private static boolean covers(Word mine, Word theirs) {
            return mine.kindId().equals(theirs.kindId())
                    && (mine.value() == null || mine.value().equals(theirs.value()));
        }

        /** 다른 조각이 가리키는 종류가 모두 이 종류 안에 있다. "신발"은 "운동화"를 모두 품지만 거꾸로는 아니다. */
        boolean includes(Piece other) {
            return other.kinds().stream()
                    .allMatch(theirs -> kinds().stream().anyMatch(mine -> covers(mine, theirs)));
        }

        boolean meansSame(Piece other) {
            return words.stream()
                    .anyMatch(mine ->
                            other.words().stream()
                                    .anyMatch(theirs ->
                                            mine.meaning() == theirs.meaning()
                                                    && mine.value() != null
                                                    && mine.value().equals(theirs.value())));
        }
    }

    private SentenceParser() {}

    /** 찾는 데 쓰지 않고 버리는 말인지. */
    static boolean isFiller(String word) {
        return FILLERS.contains(word);
    }

    /** "말고", "없는"처럼 앞의 말을 빼 달라는 말인지. */
    static boolean isNegation(String word) {
        return NOT_WANTED.containsKey(word) && !MUST_NOT.contains(word);
    }

    /** 태그와 문장을 같은 모양으로 맞춘다. 글자와 숫자만 소문자로 남긴다. */
    static String tidy(String text) {
        return tidyKeepingCommas(text).replaceAll("[,\\s]+", " ").strip();
    }

    /** "니트, 가디건"과 "니트/가디건"처럼 나란히 적은 자리를 띄어 쓴 쉼표로 남긴다. */
    private static String tidyKeepingCommas(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("(?<=[0-9]),(?=[0-9])", "")
                .replaceAll("(?<![0-9])[,/·・、&+]|[,/·・、&+](?![0-9])", " , ")
                .replaceAll("[^\\p{L}\\p{N}.,]+|(?<![0-9])\\.|\\.(?![0-9])", " ")
                .strip();
    }

    /**
     * @param dictionary 말들을 넘기면 사전에 있는 줄을 준다. 한 번만 부른다
     */
    static Understood parse(String sentence, Function<Set<String>, List<Word>> dictionary) {
        return parse(sentence, dictionary, false);
    }

    /** 종류 뒤에 붙어 다른 종류를 꾸민다. "노트북용", "니트에 어울리는" */
    private static final Pattern MODIFIES =
            Pattern.compile("(?:용|에|이?랑|와|과|[을를이가]? ?(?:되는|가능한|들어|넣|담|수납|맞는|어울리)).*");

    /**
     * 찾은 뒤에 이어서 한 말. "롱", "M", "노트북용"만으로는 뜻을 알 수 없어, 앞에서 찾던 종류를 뒤에 붙여 읽는다.
     *
     * @param kindWords 앞에서 찾던 종류를 손님이 쓴 말. 없으면 이 말만 읽는다
     */
    static More parseMore(
            String more,
            List<String> kindWords,
            Function<Set<String>, List<Word>> dictionary,
            boolean anyDomain) {
        Understood alone = parse(more, dictionary, anyDomain);
        if (kindWords.isEmpty()) {
            return new More(alone, false);
        }
        Understood together =
                parse(more + " " + String.join(" ", kindWords), dictionary, anyDomain);
        // "빵" 뒤에 "우유 빼고"는 "우유 빼고 빵"처럼 재료에서도 뺀다.
        if (together.not().allergens().size() > alone.not().allergens().size()) {
            return new More(together, true);
        }
        // "한복 말고"나 "딸기 말고" 뒤에 한복이나 딸기를 붙이면 빼 달라던 것을 다시 찾는다.
        if (!alone.not().kinds().isEmpty()
                || !alone.not().narrow().isEmpty()
                || isAnotherKind(more, alone)) {
            return new More(alone, false);
        }
        return new More(together, true);
    }

    /**
     * @param withKind 앞에서 찾던 종류를 뒤에 붙여 읽었는지
     */
    record More(Understood read, boolean withKind) {}

    /** "코트"나 "흰색 코트"는 앞의 종류를 꾸미는 말이 아니라 그것도 찾는 말이다. */
    private static boolean isAnotherKind(String more, Understood alone) {
        if (alone.kinds().isEmpty()) {
            return false;
        }
        String written = tidy(more);
        String kind = String.join(" ", alone.kindWords());
        int at = written.lastIndexOf(kind);
        return at >= 0 && !MODIFIES.matcher(written.substring(at + kind.length())).matches();
    }

    /**
     * @param anyDomain 분야가 있는 태그를 종류와 상관없이 그 뜻으로 읽는다
     */
    static Understood parse(
            String sentence, Function<Set<String>, List<Word>> dictionary, boolean anyDomain) {
        Price.Found found =
                Price.takeFrom(Allergen.apart(tidyKeepingCommas(Price.spellOutRange(sentence))));
        Amount.Found amount = Amount.takeFrom(found.rest());
        String[] written = amount.rest().strip().split("\\s+");
        String[] tokens =
                Stream.of(written).filter(token -> !token.equals(",")).toArray(String[]::new);
        String text = String.join("", tokens);
        // 띄어 쓴 자리. 끝도 들어 있다.
        Set<Integer> edges = new HashSet<>();
        // 그 가운데 쉼표로 끊은 자리
        Set<Integer> commas = new HashSet<>();
        int at = 0;
        for (String token : written) {
            edges.add(at);
            if (token.equals(",")) {
                commas.add(at);
            } else {
                at += token.length();
            }
        }
        edges.add(at);

        Map<String, List<Word>> known =
                dictionary.apply(withLengths(substrings(text), tokens)).stream()
                        .collect(Collectors.groupingBy(Word::word));
        List<Piece> pieces = pieces(text, edges, commas, known);
        // 다른 분야의 말을 뺀 사전으로 처음부터 다시 자른다. 자른 뒤에 지우면 "골프용 장갑"의 '골프'와 "아이스팩"의 한 글자 '팩'을 잘못 읽는다.
        if (!anyDomain) {
            pieces = pieces(text, edges, commas, within(pieces, commas, known));
        }
        pieces = forgetMaterials(pieces, commas);
        return read(
                pieces,
                tokens,
                edges,
                commas,
                found.price(),
                found.not(),
                new Specs(List.of(), ColorWords.NONE, amount.amount()));
    }

    private static Set<String> substrings(String text) {
        Set<String> all = new HashSet<>();
        for (int start = 0; start < text.length(); start++) {
            for (int end = start + 1; end <= Math.min(text.length(), start + LONGEST_WORD); end++) {
                all.add(text.substring(start, end));
            }
        }
        return all;
    }

    private static Set<String> withLengths(Set<String> words, String[] tokens) {
        Set<String> all = new HashSet<>(words);
        Stream.of(tokens)
                .filter(LENGTHS::contains)
                .forEach(length -> words.forEach(word -> all.add(length + word)));
        return all;
    }

    /** "롱 블랙 패딩"의 '패딩'을 '롱패딩'으로 읽는다. */
    private static List<Piece> joinLength(
            List<Piece> pieces, Set<Integer> commas, Map<String, List<Word>> known) {
        int head = target(pieces, commas, negated(pieces).all()).head();
        for (int i = 0; head >= 0 && i < pieces.size(); i++) {
            Piece length = pieces.get(i);
            Piece kind = pieces.get(head);
            // "롱, 패딩"은 나란히 적은 것이다.
            boolean apart = commas.stream().anyMatch(at -> at == length.end() || at == kind.end());
            if (!length.unknown()
                    || !LENGTHS.contains(length.text())
                    || apart
                    || isNegated(pieces, i)) {
                continue;
            }
            List<Word> joined =
                    known.getOrDefault(length.text() + kind.text(), List.of()).stream()
                            .filter(word -> word.meaning() == Meaning.KIND)
                            .toList();
            if (!joined.isEmpty()) {
                List<Piece> result = new ArrayList<>(pieces);
                result.set(i, length.skipped());
                result.set(
                        head,
                        new Piece(kind.start(), kind.end(), kind.text(), joined, false, false));
                return result;
            }
        }
        return pieces;
    }

    private static List<Piece> forgetMaterials(List<Piece> pieces, Set<Integer> commas) {
        Set<Integer> negated = negated(pieces).all();
        int head = target(pieces, commas, negated).head();
        return IntStream.range(0, pieces.size())
                .mapToObj(i -> {
                    Piece piece = pieces.get(i);
                    return i < head && !negated.contains(i) && MATERIALS.contains(piece.text())
                            ? new Piece(
                                    piece.start(),
                                    piece.end(),
                                    piece.text(),
                                    List.of(),
                                    true,
                                    false)
                            : piece;
                })
                .toList();
    }

    private static List<Piece> pieces(
            String text, Set<Integer> edges, Set<Integer> commas, Map<String, List<Word>> known) {
        List<Piece> cut =
                forgetOtherAllergies(
                        distrustCutWords(cut(text, edges, commas, known), edges), edges);
        return joinLength(readNotBefore(cancelDoubles(cut), edges), commas, known);
    }

    /**
     * "방수 안 되는 거 말고"는 방수가 되는 것을 찾는 말이다. 아니라는 말 둘을 함께 지운다.
     *
     * <p>뒤에서부터 지운다. "견과류 없는 거 아니면 안 돼요"는 "아니면 안 돼요"가 꼭 그래야 한다는 말이고, 남은 "없는"이 견과류를 뺀다.
     */
    private static List<Piece> cancelDoubles(List<Piece> pieces) {
        List<Piece> result = new ArrayList<>(pieces);
        for (int i = pieces.size() - 1; i >= 0; i--) {
            int second = CANCELS.contains(pieces.get(i).text()) ? secondNegation(result, i) : -1;
            if (second > 0) {
                // "방수 안 되는 거 상관없어"는 방수여도 되고 아니어도 된다.
                if (!EITHER.contains(result.get(second).text())) {
                    result.set(second, result.get(second).skipped());
                }
                result.set(i, result.get(i).skipped());
            }
        }
        return result;
    }

    /** 앞의 아니라는 말을 뒤집는 뒤의 아니라는 말의 자리. 없으면 -1이다. */
    private static int secondNegation(List<Piece> pieces, int first) {
        Piece kind = null;
        for (int i = first + 1; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            if (piece.negation()) {
                // "모자 없는 패딩 말고 코트"는 패딩을 빼 달라는 말이다. "방수 안 되는 가방 말고"는 방수 가방을 찾는다.
                Piece of = kind;
                boolean flips =
                        of == null
                                || !CANCELS.contains(piece.text())
                                        && pieces.subList(i, pieces.size()).stream()
                                                .filter(later -> later.has(Meaning.KIND))
                                                .allMatch(of::covers);
                return flips ? i : -1;
            }
            boolean onlyKind = piece.has(Meaning.KIND) && !piece.isModifier();
            if (piece.unknown() || (!piece.words().isEmpty() && (kind != null || !onlyKind))) {
                return -1;
            }
            kind = onlyKind ? piece : kind;
        }
        return -1;
    }

    /** "안 화려한 원피스"의 '화려한'을 빼 달라는 태그로 읽는다. "차 안 시원한 방석", "사무실 안 따뜻한 조명"의 "안"은 아니라는 말이 아니다. */
    private static List<Piece> readNotBefore(List<Piece> pieces, Set<Integer> edges) {
        List<Piece> result = new ArrayList<>(pieces);
        for (int i = 0; i + 1 < pieces.size(); i++) {
            Piece not = pieces.get(i);
            Piece tag = pieces.get(i + 1);
            boolean inside = i > 0 && canHold(pieces.get(i - 1));
            if (not.text().equals("안")
                    && edges.contains(not.start())
                    && edges.contains(not.end())
                    && !inside
                    && describes(tag)) {
                result.set(i, not.skipped());
                result.set(
                        i + 1,
                        new Piece(
                                tag.start(),
                                tag.end(),
                                tag.text(),
                                tag.words().stream().map(SentenceParser::denied).toList(),
                                false,
                                false));
            }
        }
        return result;
    }

    /** 뒤의 "안"이 그 속을 뜻할 수 있는 말. 색과 '가볍고', '학생용' 같은 태그는 아니다. */
    private static boolean canHold(Piece piece) {
        return piece.unknown()
                || ROOMS.contains(piece.text())
                || !piece.words().isEmpty()
                        && !piece.has(Meaning.COLOR)
                        && !(piece.isModifier() && piece.text().matches(".*[고용]"));
    }

    /** '화려한', '매운', '얇은'처럼 꾸미는 태그. '무선'이나 '습기제거' 앞의 "안"은 "사무실 안"일 때가 많다. */
    private static boolean describes(Piece piece) {
        return !piece.words().isEmpty()
                && piece.words().stream().allMatch(word -> word.meaning() == Meaning.TAG)
                && "한운은큰".indexOf(piece.text().charAt(piece.text().length() - 1)) >= 0;
    }

    private static boolean endsInN(char letter) {
        return letter >= '가' && letter <= '힣' && (letter - '가') % 28 == 4;
    }

    private static Word denied(Word tag) {
        return new Word(tag.word(), Meaning.NOT_TAG, tag.kindId(), tag.value(), tag.domain());
    }

    /**
     * 분야가 있는 태그는 그 분야의 종류를 찾을 때만 그 뜻이다. "초보"는 자동차용품에서는 '초보운전'이지만 기타를 찾을 때는 아니다. 종류를 모르면 분야가 있는 뜻은
     * 모두 뺀다. 빼 달라는 말은 넉넉히 읽는다.
     */
    private static Map<String, List<Word>> within(
            List<Piece> pieces, Set<Integer> commas, Map<String, List<Word>> known) {
        Set<Integer> negated = negated(pieces).all();
        int head = target(pieces, commas, negated).head();
        Set<String> domains =
                head < 0
                        ? Set.of()
                        : pieces.get(head).kinds().stream()
                                .map(Word::domain)
                                .collect(Collectors.toSet());
        Set<String> kept =
                negated.stream().map(at -> pieces.get(at).text()).collect(Collectors.toSet());
        Map<String, List<Word>> fit = new HashMap<>();
        known.forEach((text, words) -> {
            List<Word> left =
                    words.stream()
                            .filter(word ->
                                    kept.contains(text)
                                            || isKind(word)
                                            || word.domain() == null
                                            || domains.contains(word.domain())
                                            || FOR_PETS.contains(word.value()))
                            .toList();
            if (!left.isEmpty()) {
                fit.put(text, left);
            }
        });
        return fit;
    }

    /** 앞에서부터, 그 자리까지 가장 적은 값으로 자르는 방법을 적어 나간다. */
    private static List<Piece> cut(
            String text, Set<Integer> edges, Set<Integer> commas, Map<String, List<Word>> known) {
        int length = text.length();
        // [자리][앞 조각을 알아들었으면 1]
        int[][] cost = new int[length + 1][2];
        Piece[][] last = new Piece[length + 1][2];
        int[][] before = new int[length + 1][2];
        for (int[] row : cost) {
            row[0] = row[1] = Integer.MAX_VALUE;
        }
        cost[0][1] = 0;
        for (int start = 0; start < length; start++) {
            for (int state = 0; state < 2; state++) {
                if (cost[start][state] == Integer.MAX_VALUE) {
                    continue;
                }
                boolean open = state == 1 || edges.contains(start);
                for (int end = start + 1; end <= Math.min(length, start + LONGEST_WORD); end++) {
                    if (commas.contains(end - 1) && end - 1 > start) {
                        break;
                    }
                    Piece piece = piece(text, start, end, open, edges, known);
                    if (piece != null) {
                        step(cost, last, before, state, piece, PIECE_COST);
                    }
                }
                String one = text.substring(start, start + 1);
                Piece unknown = new Piece(start, start + 1, one, List.of(), true, false);
                step(cost, last, before, state, unknown, UNKNOWN_COST);
            }
        }
        List<Piece> pieces = new ArrayList<>();
        int state = cost[length][1] <= cost[length][0] ? 1 : 0;
        for (int end = length; end > 0; ) {
            Piece piece = last[end][state];
            pieces.addFirst(piece);
            state = before[end][state];
            end = piece.start();
        }
        return pieces;
    }

    private static void step(
            int[][] cost, Piece[][] last, int[][] before, int state, Piece piece, int price) {
        int next = piece.unknown() ? 0 : 1;
        int total = cost[piece.start()][state] + price;
        if (total < cost[piece.end()][next]) {
            cost[piece.end()][next] = total;
            last[piece.end()][next] = piece;
            before[piece.end()][next] = state;
        }
    }

    private static Piece piece(
            String text,
            int start,
            int end,
            boolean open,
            Set<Integer> edges,
            Map<String, List<Word>> known) {
        String part = text.substring(start, end);
        List<Word> words = readable(text, start, end, open, edges, known);
        if (!words.isEmpty()) {
            return new Piece(start, end, part, words, false, false);
        }
        boolean crab = part.startsWith("게") && (start == 0 || !endsInN(text.charAt(start - 1)));
        int thing = open && !crab && THINGS.indexOf(part.charAt(0)) >= 0 ? 1 : 0;
        // "저알러지 사료"의 "알러지"는 따로 떼지 않는다.
        if (isNegation(text, start + thing, end, edges) && (open || !MUST_NOT.contains(part))) {
            return new Piece(start, end, part.substring(thing), words, false, true);
        }
        return FILLERS.contains(part) && (part.length() > 1 || open)
                ? new Piece(start, end, part, words, false, false)
                : null;
    }

    private static boolean isNegation(String text, int start, int end, Set<Integer> edges) {
        Integer space = NOT_WANTED.get(text.substring(start, end));
        if (space == null) {
            return false;
        }
        int last = start + Math.max(space, 0);
        // "빼빼로"의 "빼"와 "말고 다운 패딩"의 "말고 다"는 아니라는 말이 아니다. "가방은 별로 안 큰"의 "별로"도 아니다.
        return (end - last > 1 || edges.contains(end))
                && (end == text.length() || !text.startsWith("별로", last) || end - last > 2)
                && (!text.startsWith("안먹", start)
                        || THING_BEFORE.matcher(text.substring(0, start)).matches()
                        || Allergen.endsWithOne(text.substring(0, start)))
                && !(text.startsWith("못먹", start)
                        && MEAL_BEFORE.matcher(text.substring(0, start)).matches())
                && IntStream.range(start + 1, end)
                        .allMatch(at -> at == last || !edges.contains(at));
    }

    /** 이 자리에서 믿을 수 있는 말의 뜻. 다른 낱말을 자른 것 같으면 비운다. */
    private static List<Word> readable(
            String text,
            int start,
            int end,
            boolean open,
            Set<Integer> edges,
            Map<String, List<Word>> known) {
        String part = text.substring(start, end);
        List<Word> words = known.getOrDefault(part, List.of());
        if (words.isEmpty()) {
            return words;
        }
        boolean cutLetter = part.length() == 1 && !(open && closes(text, end, edges, words));
        boolean cutHomegrown = part.equals(HOMEGROWN) && !edges.contains(start);
        // "카니발 매트"는 모르는 '카니'와 '발매트'가 아니다.
        boolean cutsOther =
                !open && crosses(start, end, edges)
                        || breaksNextToken(text, start, end, edges, known)
                        || leavesRest(text, start, end, edges, known)
                        || cutsLacking(text, start, end, known)
                        || hidesKind(text, start, end, edges, known);
        return cutLetter || cutHomegrown || cutsOther ? List.of() : words;
    }

    // "롱 패딩"은 "롱패딩"이지만 "라운드 티셔츠"는 "라운드티"와 "셔츠"가 아니다. 띄어 쓴 다음 낱말의 첫머리에 있는 말("티셔츠")을 끊지 않는다.
    private static boolean breaksNextToken(
            String text, int start, int end, Set<Integer> edges, Map<String, List<Word>> known) {
        int token = end;
        while (token > start && !edges.contains(token)) {
            token--;
        }
        if (token == start || token == end) {
            return false;
        }
        String next = text.substring(token, tokenEnd(end, edges));
        return IntStream.rangeClosed(end - token + 1, next.length())
                .anyMatch(length -> known.containsKey(next.substring(0, length)));
    }

    // "거실 장식"은 "거실장"과 모르는 "식"이 아니다. 띄어 쓴 자리를 넘는 말은 뒤 낱말에 모르는 글자를 남기지 않을 때만 믿는다.
    private static boolean leavesRest(
            String text, int start, int end, Set<Integer> edges, Map<String, List<Word>> known) {
        String rest = text.substring(end, tokenEnd(end, edges));
        return !rest.isEmpty()
                && crosses(start, end, edges)
                && IntStream.rangeClosed(1, rest.length())
                        .mapToObj(length -> rest.substring(0, length))
                        .noneMatch(word ->
                                PARTICLES.contains(word)
                                        || FILLERS.contains(word)
                                        || (word.length() > 1 && known.containsKey(word)));
    }

    // "체크무늬 없는 셔츠"는 '체크'와 '무늬없는'이 아니라 '체크무늬'가 없는 것이다.
    private static boolean cutsLacking(
            String text, int start, int end, Map<String, List<Word>> known) {
        return IntStream.range(start + 1, end)
                .filter(at -> isNegation(text.substring(at, end)))
                .anyMatch(at ->
                        IntStream.range(Math.max(0, at - LONGEST_WORD), start)
                                .anyMatch(from -> known.containsKey(text.substring(from, at))));
    }

    // "기타 입문"은 태그 '기타입문'이 아니라 기타를 찾는 말이다. 띄어 쓴 낱말이 종류이면 태그로 이어 읽지 않는다. "빨대 달린"은 뒤에 오는 것을 꾸미니 잇는다.
    private static boolean hidesKind(
            String text, int start, int end, Set<Integer> edges, Map<String, List<Word>> known) {
        String part = text.substring(start, end);
        if (part.endsWith(ATTACHED) || known.get(part).stream().anyMatch(SentenceParser::isKind)) {
            return false;
        }
        int[] cuts =
                IntStream.rangeClosed(start, end)
                        .filter(at -> at == start || at == end || edges.contains(at))
                        .toArray();
        return cuts.length > 2
                && IntStream.range(1, cuts.length)
                        .mapToObj(i -> text.substring(cuts[i - 1], cuts[i]))
                        .anyMatch(token ->
                                known.getOrDefault(token, List.of()).stream()
                                        .anyMatch(SentenceParser::isKind));
    }

    private static boolean crosses(int start, int end, Set<Integer> edges) {
        return IntStream.range(start + 1, end).anyMatch(edges::contains);
    }

    private static int tokenEnd(int at, Set<Integer> edges) {
        int end = at;
        while (!edges.contains(end)) {
            end++;
        }
        return end;
    }

    // 한 글자는 다른 말의 일부일 때가 많다. "컵"은 "컵을"에서는 컵이지만 "컵홀더"에서는 아니다.
    private static boolean closes(String text, int end, Set<Integer> edges, List<Word> words) {
        if (edges.contains(end) || words.getFirst().meaning() == Meaning.COLOR) {
            return true;
        }
        return PARTICLES.contains(text.substring(end, tokenEnd(end, edges)));
    }

    /** 알아들은 말에 모르는 글자가 바로 붙어 있으면 다른 말이다. "가방끈"은 가방이 아니고 "니트릴"은 니트가 아니다. */
    private static List<Piece> distrustCutWords(List<Piece> pieces, Set<Integer> edges) {
        List<Piece> result = new ArrayList<>();
        for (int i = pieces.size() - 1; i >= 0; i--) {
            Piece piece = pieces.get(i);
            boolean glued =
                    !result.isEmpty()
                            && result.getFirst().unknown()
                            && !edges.contains(piece.end());
            // "거실"의 "거"처럼 낱말 첫머리의 한 글자도 믿지 않는다. "니트를"의 "를"은 둔다.
            boolean cut = piece.text().length() == 1 && edges.contains(piece.start());
            if (glued && (piece.unknown() || !piece.words().isEmpty() || cut)) {
                Piece next = result.removeFirst();
                String text = piece.text() + next.text();
                piece = new Piece(piece.start(), next.end(), text, List.of(), true, false);
            }
            result.addFirst(piece);
        }
        return result;
    }

    private static Understood read(
            List<Piece> pieces,
            String[] tokens,
            Set<Integer> edges,
            Set<Integer> commas,
            Price price,
            Price notPrice,
            Understood.Specs specs) {
        Negated negated = negated(pieces);
        Target target = target(pieces, commas, negated.all());
        int head = target.head();
        Set<String> colors = new LinkedHashSet<>();
        Set<String> notColors = new LinkedHashSet<>();
        Set<String> sameColors = new HashSet<>();
        Set<String> tags = new LinkedHashSet<>();
        Set<String> notTags = new LinkedHashSet<>();
        Set<Long> notKinds = new LinkedHashSet<>();
        Set<String> notNarrow = new LinkedHashSet<>();
        Set<String> fronts = new LinkedHashSet<>();
        Set<String> hints = new LinkedHashSet<>();
        Map<String, Integer> domains = new HashMap<>();
        Map<Integer, List<Allergen>> allergens = allergens(pieces, commas, head);
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            boolean not = negated.unwanted().contains(i);
            if (i == head || negated.ignored().contains(i) || (allergens.containsKey(i) && !not)) {
                continue;
            }
            for (Word word : piece.words()) {
                switch (word.meaning()) {
                    // "검은 가방 있는데 검은색 말고"는 검은색을 뺀다. "하늘색 말고 파란색"은 사전의 색이 같아 가리지 못하니, 파란색을 찾되 맞다고 하지
                    // 않는다.
                    case COLOR -> {
                        if (not) {
                            colors.remove(word.value());
                            notColors.add(word.value());
                        } else {
                            colors.add(word.value());
                            if (notColors.remove(word.value())) {
                                sameColors.add(word.value());
                            }
                        }
                    }
                    case TAG -> (not ? notTags : tags).add(word.value());
                    // "안 매운 거 말고"는 매운 것을 찾는 말이다.
                    case NOT_TAG -> (not ? tags : notTags).add(word.value());
                    case KIND -> {
                        if (piece.isModifier() || target.wider().contains(i)) {
                            continue;
                        }
                        if (target.fronts().contains(i)) {
                            fronts.add(piece.text());
                        } else if (!not) {
                            hints.add(piece.text());
                        } else if (word.value() == null) {
                            notKinds.add(word.kindId());
                        } else {
                            notNarrow.add(word.value());
                        }
                    }
                }
            }
            if (!not) {
                piece.words().stream()
                        .map(Word::domain)
                        .filter(domain -> domain != null)
                        .distinct()
                        .forEach(domain -> domains.merge(domain, 1, Integer::sum));
            }
        }
        negated.absent().forEach(i -> notNarrow.add(pieces.get(i).text()));
        List<Word> kinds = head < 0 ? List.of() : pieces.get(head).kinds();
        // "밀가루 없는 빵"은 이름에 밀가루가 없다고 맞는 것이 아니다. 알레르기가 있는 손님에게 맞다고 하지 않는다.
        List<String> notSure =
                Stream.of(
                                allergens.keySet().stream().map(pieces::get),
                                negated.absent().stream()
                                        .map(pieces::get)
                                        .filter(piece ->
                                                piece.kinds().stream()
                                                        .anyMatch(SentenceParser::isFood)),
                                negated.unwanted().stream()
                                        .map(pieces::get)
                                        .filter(piece ->
                                                piece.words().stream()
                                                        .map(Word::value)
                                                        .anyMatch(sameColors::contains)),
                                // 무슨 알레르기인지 모르면 어느 음식도 맞다고 하지 않는다.
                                pieces.stream()
                                        .filter(piece ->
                                                kinds.stream().anyMatch(SentenceParser::isFood)
                                                        && piece.unknown()
                                                        && Allergen.isAllergy(piece.text())))
                        .flatMap(Function.identity())
                        .map(Piece::text)
                        .distinct()
                        .toList();
        Set<Long> kindIds =
                kinds.stream()
                        .map(Word::kindId)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        // "패딩 말고 옷"은 옷에서 패딩을 뺀다. "과일 말고 딸기"의 과일은 빼면 딸기도 사라진다.
        if (notKinds.containsAll(kindIds)) {
            notKinds.removeAll(kindIds);
        }
        kindIds.removeAll(notKinds);
        return new Understood(
                List.copyOf(kindIds),
                likely(kinds, domains),
                narrow(kinds),
                List.of(),
                false,
                head < 0 ? List.of() : asWritten(pieces.get(head), tokens),
                List.copyOf(colors),
                List.copyOf(tags),
                Map.of(),
                fronts.stream()
                        .map(front -> new Understood.Front(List.of(front), List.of(), List.of()))
                        .toList(),
                List.copyOf(hints),
                List.of(),
                Stream.concat(
                                pieces.stream().filter(Piece::unknown).map(Piece::text),
                                notSure.stream())
                        .distinct()
                        .toList(),
                modifiers(pieces, head, edges).stream()
                        .filter(word -> !notSure.contains(word))
                        .toList(),
                new Understood.Not(
                        List.copyOf(notKinds),
                        List.copyOf(notNarrow),
                        List.copyOf(notColors),
                        List.copyOf(notTags),
                        Stream.concat(
                                        IntStream.range(0, pieces.size())
                                                .filter(i ->
                                                        pieces.get(i).unknown()
                                                                && isNegated(pieces, i))
                                                .mapToObj(i -> pieces.get(i).text()),
                                        notSure.stream())
                                .distinct()
                                .toList(),
                        notPrice,
                        allergens.values().stream().flatMap(List::stream).distinct().toList()),
                Understood.Opposite.NONE,
                price,
                specs);
    }

    /**
     * @param head 찾는 종류의 자리. 없으면 -1이다
     * @param wider 찾는 종류를 넓게 다시 말한 자리. "운동화 신발"의 "신발"
     * @param fronts 찾는 종류 바로 앞에 붙은 다른 종류의 자리. "노트북 가방"의 "노트북"
     */
    private record Target(int head, Set<Integer> wider, Set<Integer> fronts) {}

    /** 우리말은 찾는 것이 맨 뒤에 온다. "니트 원피스"는 원피스다. 앞에 붙은 종류는 색과 태그, 잇는 말만 건너뛰며 찾는다. */
    private static Target target(List<Piece> pieces, Set<Integer> commas, Set<Integer> except) {
        int head = lastKind(pieces, except);
        Set<Integer> wider = new HashSet<>();
        Set<Integer> fronts = new HashSet<>();
        for (int i = head - 1; i >= 0 && !except.contains(i); i--) {
            Piece piece = pieces.get(i);
            if (commas.contains(piece.end())) {
                // "니트, 가디건"의 니트는 가디건을 꾸미지 않는다.
                break;
            }
            if (piece.isModifier() || LINKS.contains(piece.text())) {
                continue;
            }
            if (!piece.has(Meaning.KIND)) {
                break;
            }
            if (piece.includes(pieces.get(head))) {
                // "신발 운동화"는 운동화다.
                wider.add(i);
                continue;
            }
            if (fronts.isEmpty() && pieces.get(head).includes(piece)) {
                wider.add(head);
                head = i;
            } else if (!piece.covers(pieces.get(head)) && !pieces.get(head).covers(piece)) {
                // "화장품 쿠션"처럼 뜻이 겹치면 다른 종류의 말이 아니다. 순서에만 쓴다.
                fronts.add(i);
            }
        }
        return new Target(head, wider, fronts);
    }

    /**
     * 찾는 종류를 앞에서 꾸미는 모르는 말. "패딩 세탁소"의 "세탁소"는 찾는 것 자체이고, "뽀글이 말고 패딩"의 "뽀글이"는 빼 달라는 말이라 넣지 않는다.
     * "돌침대"의 "돌"처럼 다른 말을 만든 것과 "미국산", 빼면 반대인 것을 틀 수 있는 "롱"도 넣지 않는다.
     */
    private static List<String> modifiers(List<Piece> pieces, int head, Set<Integer> edges) {
        Set<String> found = new LinkedHashSet<>();
        Set<String> others = new HashSet<>();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            if (piece.unknown()) {
                boolean modifies =
                        i < head
                                && !isNegated(pieces, i)
                                && !maybeNot(pieces, i)
                                && !changesWord(pieces, i, edges)
                                && !LENGTHS.contains(piece.text())
                                && !PLACE_OF_ORIGIN.matcher(piece.text()).matches();
                (modifies ? found : others).add(piece.text());
            }
        }
        found.removeAll(others);
        return List.copyOf(found);
    }

    /**
     * 뒤의 말을 다른 말로 바꾼다. "인조가죽"은 가죽이 아니고 "돌침대"는 그냥 침대가 아니다. 띄어 쓴 "인조 가죽"과 "돌 침대"도 같다. 종류 앞의 두 글자부터는
     * 꾸민 것("생활패딩")으로 본다.
     */
    private static boolean changesWord(List<Piece> pieces, int at, Set<Integer> edges) {
        String text = pieces.get(at).text();
        boolean letter = text.length() == 1;
        Piece after = pieces.get(at + 1);
        if (edges.contains(after.start())) {
            return !after.words().isEmpty()
                    && ((letter && !PLAIN_LETTERS.contains(text))
                            || (NOT_REAL.contains(text) && !after.has(Meaning.KIND))
                            || (NOT_LEATHER.contains(text) && after.text().endsWith(LEATHER)));
        }
        for (int i = at; !edges.contains(pieces.get(i).end()); i++) {
            Piece next = pieces.get(i + 1);
            if (!next.words().isEmpty()) {
                return !next.has(Meaning.KIND) || letter;
            }
        }
        return false;
    }

    /** "검은색 아니길 바라는 가방"의 "아니길"은 모르는 말이지만, 빼고 찾으면 검은색을 맞는 것으로 보여 준다. */
    private static boolean maybeNot(List<Piece> pieces, int at) {
        int before = at - 1;
        while (before >= 0
                && pieces.get(before).words().isEmpty()
                && !pieces.get(before).unknown()) {
            before--;
        }
        return before >= 0
                && !pieces.get(before).unknown()
                && MAYBE_NOT.matcher(pieces.get(at).text()).matches();
    }

    private static boolean isNegated(List<Piece> pieces, int at) {
        int next = at + 1;
        while (next < pieces.size()
                && pieces.get(next).words().isEmpty()
                && !pieces.get(next).unknown()
                && !pieces.get(next).negation()) {
            next++;
        }
        return next < pieces.size()
                && pieces.get(next).negation()
                && !EITHER.contains(pieces.get(next).text());
    }

    private static int lastKind(List<Piece> pieces, Set<Integer> except) {
        for (int i = pieces.size() - 1; i >= 0; i--) {
            if (pieces.get(i).has(Meaning.KIND) && !except.contains(i)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @param unwanted 뺄 말의 자리
     * @param absent 없어야 하는 것의 자리. "후드 없는 패딩"은 이름에 후드가 있는 패딩을 뺀다
     * @param ignored 원하는 것도 뺄 것도 아닌 말의 자리. "빨간 니트 말고 가디건"의 "빨간"은 가디건의 색이 아니다
     */
    private record Negated(Set<Integer> unwanted, Set<Integer> absent, Set<Integer> ignored) {

        Set<Integer> all() {
            Set<Integer> all = new HashSet<>(unwanted);
            all.addAll(ignored);
            return all;
        }
    }

    /** '말고' 앞에서 가장 가까운 알아들은 말과 그 말에 '도'로 이어진 말을 뺀다. 종류를 빼면 그 앞에서 꾸미는 말도 함께 본다. */
    private static Negated negated(List<Piece> pieces) {
        Negated result = new Negated(new HashSet<>(), new HashSet<>(), new HashSet<>());
        // 뺄 종류의 자리마다, 그 종류를 꾸미는 말의 자리
        Map<Integer, List<Integer>> kinds = new LinkedHashMap<>();
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).negation()) {
                refuseBefore(pieces, i, result, kinds);
            }
        }
        Set<Integer> inside = new HashSet<>(kinds.keySet());
        kinds.values().forEach(inside::addAll);
        int head = lastKind(pieces, inside);
        kinds.forEach((kind, modifiers) -> {
            if (head < 0 && !modifiers.isEmpty()) {
                // "빨간 립스틱 말고 핑크로"는 립스틱을 빼 달라는 말이 아니다.
                result.unwanted().addAll(modifiers);
            } else if (head >= 0
                    && !modifiers.isEmpty()
                    && pieces.get(kind).covers(pieces.get(head))) {
                // "검은 캐리어 말고 흰 캐리어"는 캐리어에서 검은색만 뺀다.
                result.ignored().add(kind);
                for (int modifier : modifiers) {
                    boolean wantedToo =
                            IntStream.range(0, pieces.size())
                                    .filter(i -> !inside.contains(i))
                                    .filter(i -> !result.unwanted().contains(i))
                                    .anyMatch(i -> pieces.get(i).meansSame(pieces.get(modifier)));
                    (wantedToo ? result.ignored() : result.unwanted()).add(modifier);
                }
            } else {
                result.unwanted().add(kind);
                result.ignored().addAll(modifiers);
            }
        });
        return result;
    }

    /** {@code at}에 있는 아니라는 말이 앞의 어디까지 걸리는지 본다. */
    private static void refuseBefore(
            List<Piece> pieces, int at, Negated result, Map<Integer, List<Integer>> kinds) {
        boolean kindFollows =
                pieces.subList(at, pieces.size()).stream()
                        .anyMatch(piece -> piece.has(Meaning.KIND));
        String not = pieces.get(at).text();
        boolean either = EITHER.contains(not);
        boolean joined = true;
        int kind = -1;
        for (int back = at - 1; back >= 0; back--) {
            Piece piece = pieces.get(back);
            if (piece.unknown() && HAVING.contains(piece.text())) {
                continue;
            }
            if (cannotEat(not) && !Allergen.of(piece.text()).isEmpty()) {
                // "우유 계란 알레르기"는 둘 다 못 먹는다는 말이고, "초콜릿 땅콩 알레르기"는 초콜릿을 찾는 말이다.
                joined |=
                        !Allergen.of(pieces.get(back + 1).text()).isEmpty()
                                && Allergen.isName(piece.text())
                                && !piece.covers(pieces.get(back + 1));
                if (piece.unknown()) {
                    joined = false;
                    continue;
                }
            }
            if (piece.unknown()
                    || piece.negation()
                    || (!joined && CLAUSE_ENDS.contains(piece.text()))) {
                break;
            }
            // "흰색, 검은색 말고"는 둘 다 빼 달라는 말이다.
            joined |= piece.has(Meaning.COLOR) && pieces.get(back + 1).has(Meaning.COLOR);
            if (piece.words().isEmpty()) {
                joined |= JOINERS.contains(piece.text());
            } else if (joined && (kind < 0 || !piece.isModifier())) {
                if (piece.isModifier()) {
                    (either ? result.ignored() : result.unwanted()).add(back);
                } else if (either || isAsking(pieces, at, back)) {
                    break;
                } else {
                    kinds.put(back, new ArrayList<>());
                    if (isWithout(not)) {
                        result.absent().add(back);
                    }
                    kind = back;
                }
                joined = false;
            } else if (kind >= 0
                    && !isWithout(not)
                    && (piece.isModifier()
                            || (kindFollows && !pieces.get(back + 1).words().isEmpty()))) {
                kinds.get(kind).add(back);
            } else {
                break;
            }
        }
    }

    private static boolean isWithout(String negation) {
        return WITHOUT.contains(negation) || MUST_NOT.contains(negation);
    }

    private static boolean cannotEat(String negation) {
        return MUST_NOT_EAT.contains(negation) || negation.matches("[못안]먹.*");
    }

    private static Stream<String> withEndings(String allergy) {
        return Stream.concat(
                Stream.of("", "예요", "이에요", "입니다", "인", "인데", "라", "라서").map(allergy::concat),
                Stream.of("_", "가_", "도_")
                        .flatMap(particle ->
                                words(
                                                "있는 있는데 있는데요 있어 있어요 있어서 있고 있음 있습니다 있으신 때문에 때문이라 환자 체질"
                                                        + " 심한 심해 심해요 심해서 나는 나요 나서 생겨요 생기는 올라와요 유발")
                                        .stream()
                                        .map(ending -> allergy + particle + ending)));
    }

    /** 먹지 못하는 재료와 이어지지 않은 "알레르기"를 모르는 말로 되돌린다. "꽃가루 알레르기 마스크", "강아지알러지 사료" */
    private static List<Piece> forgetOtherAllergies(List<Piece> pieces, Set<Integer> edges) {
        List<Piece> result = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            boolean gluedAfter =
                    i > 0
                            && piece.unknown()
                            && MUST_NOT.contains(pieces.get(i - 1).text())
                            && result.getLast().unknown()
                            && !edges.contains(piece.start());
            if (gluedAfter) {
                // "알러지케어"
                Piece before = result.removeLast();
                String text = before.text() + piece.text();
                result.add(new Piece(before.start(), piece.end(), text, List.of(), true, false));
                continue;
            }
            if (!piece.negation()
                    || !MUST_NOT.contains(piece.text())
                    || isEaten(pieces, i, lastMeaningful(pieces, i))) {
                result.add(piece);
                continue;
            }
            String word =
                    Allergen.ALLERGY.stream()
                            .filter(piece.text()::startsWith)
                            .findFirst()
                            .orElse(piece.text());
            int start = piece.start();
            int end = start + word.length();
            if (!edges.contains(start) && !result.isEmpty()) {
                Piece glued = result.removeLast();
                start = glued.start();
                word = glued.text() + word;
            }
            result.add(new Piece(start, end, word, List.of(), true, false));
            if (end < piece.end()) {
                String ending = piece.text().substring(piece.text().length() - piece.end() + end);
                result.add(new Piece(end, piece.end(), ending, List.of(), false, false));
            }
        }
        return result;
    }

    /** 앞에서 가장 가까운, 뜻이 있는 조각의 자리. 없으면 -1이다. */
    private static int lastMeaningful(List<Piece> pieces, int at) {
        int before = at - 1;
        while (before >= 0
                && (pieces.get(before).unknown()
                        ? HAVING.contains(pieces.get(before).text())
                        : pieces.get(before).words().isEmpty())) {
            before--;
        }
        return before;
    }

    /** {@code at}의 "알레르기"나 "못 먹는"이 {@code food}를 두고 한 말인지. 모르는 음식은 뒤에 찾는 것이 따로 있을 때만 그렇게 본다. */
    private static boolean isEaten(List<Piece> pieces, int at, int food) {
        if (food < 0 || pieces.get(food).negation()) {
            return false;
        }
        Piece piece = pieces.get(food);
        return !Allergen.of(piece.text()).isEmpty()
                || (cannotEat(pieces.get(at).text())
                        && piece.kinds().stream().anyMatch(SentenceParser::isFood)
                        && pieces.subList(at, pieces.size()).stream()
                                .anyMatch(later -> later.has(Meaning.KIND)));
    }

    /** 먹으면 안 된다고 한 재료. 그 말의 자리마다 모은다. */
    private static Map<Integer, List<Allergen>> allergens(
            List<Piece> pieces, Set<Integer> commas, int head) {
        Map<Integer, List<Allergen>> found = new LinkedHashMap<>();
        // 유아 분야에서 재료를 적는 것은 분유뿐이다.
        if (head >= 0
                && !pieces.get(head).text().endsWith("분유")
                && pieces.get(head).kinds().stream()
                        .noneMatch(kind -> WITH_INGREDIENTS.contains(kind.domain()))) {
            return found;
        }
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            // "무첨가"는 태그이기도 하다.
            boolean lacks = piece.negation() || LACKS.contains(piece.text());
            if (lacks && !EITHER.contains(piece.text())) {
                refuseToEat(pieces, commas, head, i, found);
            }
            // "알레르기가 있어요. 견과류. 과자"
            if (piece.unknown() && Allergen.isAllergy(piece.text())) {
                int next = i + 1;
                while (next < pieces.size()
                        && !pieces.get(next).unknown()
                        && !pieces.get(next).negation()
                        && pieces.get(next).words().isEmpty()) {
                    next++;
                }
                if (next > i + 1
                        && next < pieces.size()
                        && next != head
                        && pieces.get(i + 1).text().startsWith("있")) {
                    List<Allergen> said = Allergen.of(pieces.get(next).text());
                    if (!said.isEmpty()) {
                        found.put(next, said);
                    }
                }
            }
        }
        return found;
    }

    /** {@code at}에 있는 아니라는 말이 재료를 두고 한 말이면 앞의 재료를 모은다. 이어서 적은 재료("우유 계란 없는 빵")도 함께 모은다. */
    private static void refuseToEat(
            List<Piece> pieces,
            Set<Integer> commas,
            int head,
            int at,
            Map<Integer, List<Allergen>> found) {
        String not = pieces.get(at).text();
        boolean without = isWithout(not);
        boolean first = true;
        for (int i = at - 1; i >= 0 && i != head && !pieces.get(i).negation(); i--) {
            Piece piece = pieces.get(i);
            if (piece.unknown() && HAVING.contains(piece.text())) {
                without |= INSIDE.contains(piece.text());
                continue;
            }
            if (!piece.unknown() && piece.words().isEmpty()) {
                if (!first && CLAUSE_ENDS.contains(piece.text())) {
                    return;
                }
                continue;
            }
            List<Allergen> said = Allergen.of(piece.text());
            if (said.isEmpty()
                    && first
                    && cannotEat(not)
                    && piece.kinds().stream().anyMatch(SentenceParser::isFood)) {
                said = List.of(Allergen.named(piece.text()));
            }
            // "땅콩 빼고 견과류"는 견과류에서 땅콩만 빼 달라는 말이다.
            boolean leavesOut =
                    head >= 0
                            && LEAVES_OUT.matcher(not).matches()
                            && !pieces.get(head).covers(piece);
            if (said.isEmpty() || !(without || leavesOut)) {
                return;
            }
            found.put(i, said);
            first = false;
        }
    }

    /** "가죽 가방 없음?"은 가방을 빼 달라는 말이 아니라 있는지 묻는 말이다. "패딩 모자 없음"은 모자를 뺀다. */
    private static boolean isAsking(List<Piece> pieces, int at, int kind) {
        return at == pieces.size() - 1
                && pieces.get(at).text().equals("없음")
                && lastKind(pieces, Set.of(kind)) < 0;
    }

    private static List<String> asWritten(Piece piece, String[] tokens) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        for (String token : tokens) {
            int from = Math.max(start, piece.start());
            int to = Math.min(start + token.length(), piece.end());
            if (from < to) {
                parts.add(token.substring(from - start, to - start));
            }
            start += token.length();
        }
        return parts;
    }

    // 여러 뜻 가운데 하나라도 종류 전체를 가리키면 좁히지 않는다.
    private static List<String> narrow(List<Word> kinds) {
        List<String> parts = kinds.stream().map(Word::value).distinct().toList();
        return parts.size() == 1 && parts.getFirst() != null ? parts : List.of();
    }

    /** 한 말이 여러 분야의 종류를 뜻하면, 함께 쓴 말이 가장 많이 가리키는 분야를 고른다. 비기면 고르지 않는다. */
    private static List<Long> likely(List<Word> kinds, Map<String, Integer> domains) {
        Map<String, Integer> votes = new HashMap<>();
        kinds.forEach(kind -> votes.put(kind.domain(), domains.getOrDefault(kind.domain(), 0)));
        int most = votes.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<String> winners =
                votes.keySet().stream().filter(domain -> votes.get(domain) == most).toList();
        if (votes.size() < 2 || most == 0 || winners.size() > 1) {
            return List.of();
        }
        return kinds.stream()
                .filter(kind -> kind.domain().equals(winners.getFirst()))
                .map(Word::kindId)
                .toList();
    }

    private static boolean isKind(Word word) {
        return word.meaning() == Meaning.KIND;
    }

    private static boolean isFood(Word kind) {
        return FOOD.equals(kind.domain());
    }

    private static Set<String> words(String text) {
        return Set.copyOf(List.of(text.split(" +")));
    }

    private static Set<String> squeezed(Set<String> words) {
        return words.stream().map(SentenceParser::squeeze).collect(Collectors.toUnmodifiableSet());
    }

    private static String squeeze(String word) {
        return word.replace("_", "");
    }
}
