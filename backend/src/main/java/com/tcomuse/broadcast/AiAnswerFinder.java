package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Story;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** 손님의 글에 답할 이야기를 대본에서 찾는다. AI를 부르지 않고 낱말만 견주는 임시 방법이다(#316). 대본에 없는 것을 지어내지 않지만, 돌려 말한 질문은 놓친다. */
final class AiAnswerFinder {

    /** 손님이 쓰는 말과, 대본의 제목·때·근거에 적히는 말. */
    private static final Map<Pattern, List<String>> ASKING = new LinkedHashMap<>();

    private static final String[] COMPARING = {"고민", "견줄", "견줘"};

    static {
        ask("가격|비싸|비싼|값이|값은|할인|몇 ?원|얼마 ?(예요|에요|이에요|인가|죠|지|임)?[?!. ~]*$", "가격");
        ask(
                "사이즈|싸이즈|치수|크기|크나|큰가|커요|작나|작은가|작아요|라지|스몰|몸무게|키가|키는|키 ?\\d|몇 ?호"
                        + "|\\d{3} ?(cm|센치)|어깨|가슴|소매|품이|품은|핏|맞을까",
                "사이즈", "치수", "크기");
        ask("기장|길이|총장|무릎|긴가|짧은가|짧아요|길어요", "길이", "기장", "총장", "무릎");
        ask("배송|언제 ?와|언제 ?오|도착|며칠|발송|언제 ?보내|얼마나 ?걸", "배송", "보내");
        ask("교환|반품|환불", "교환", "반품");
        ask("세탁|빨래|빨아|빨 수|드라이|건조기|씻", "세탁", "빨래", "씻");
        ask("방수|비 ?오|비 ?와|비 ?맞|비에|젖|눈 ?오|눈 ?와|눈 ?맞", "방수");
        ask("무게|무거|무겁|가벼|가볍|몇 ?그램|몇 ?키로", "무게", "무겁");
        ask("따뜻|따듯|추위|추워|추운|춥|영하|한겨울|두께|두꺼|두껍|보온", "추위", "두께", "따뜻");
        ask("지하철|실내|더워|더운|덥|더울", "지하철", "덥");
        ask("깃털|털 ?빠", "깃털");
        ask("색깔|색상|색은|색이|색도|색 |컬러", "색");
        ask("(남자|여자)(?! ?친구)|남성|여성|성별|남녀", "여성용", "남성용", "남녀");
        ask("소재|재질|충전재|거위|오리", "충전재", "소재");
        ask("(?i)\\bai|에이아이|로봇|기계|사람이", "AI");
        ask("추천|뭐 ?사|골라|어떤 ?게|뭐가 ?(나|더|제일|달)|차이|비교|[둘셋] ?중", COMPARING);
    }

    /** 옷 여럿을 견주는 말. "뭐가 제일 따뜻해?"는 한 옷의 두께가 아니라 견준 이야기로 답한다. */
    private static final Pattern COMPARE =
            Pattern.compile("(뭐가|어떤 ?게|어느 ?게|뭘) ?(나|더|제일|가장|달)|차이|비교|[둘셋] ?중");

    private static final Pattern ONE_THING = Pattern.compile("사이즈|싸이즈|치수|색");

    private static final List<String> PRICE = List.of("가격");
    private static final Pattern SAYS_PRICE = Pattern.compile("가격|비싸|비싼|값|할인|원");

    private static void ask(String said, String... written) {
        ASKING.put(Pattern.compile(said), List.of(written));
    }

    private static final Pattern QUESTION =
            Pattern.compile("[?？]|나요|까요|가요|은지|는지|인지|얼마|어때|언제|어떻게|몇|무슨|어떤|뭐|되나|알려|궁금|추천");

    private static final Pattern LAUGH = Pattern.compile("ㅋㅋ|ㅎㅎ|ㅠㅠ|ㅜㅜ");

    /** 어느 글에나 있어 무엇을 묻는지 알려 주지 않는 말. */
    private static final Set<String> COMMON =
            Set.of(
                    "있어", "있나", "있는", "이거", "그거", "저거", "이건", "그건", "오늘", "지금", "정말", "진짜", "혹시",
                    "그럼", "저는", "제가", "나는", "어떻", "어떤", "무슨", "뭐가", "얼마", "언제", "하나", "좋은", "좋아",
                    "좋을", "입어", "입으", "입을", "입고", "물을", "손님", "방송", "채팅", "많이", "너무", "같이", "그냥",
                    "이요", "해요", "돼요", "되나", "되는", "할까", "하나요", "이런", "저런", "그런", "어디", "보여", "어때");

    /** 붙은 말을 떼어 이름만 남긴다. "주머니도", "지퍼인가요". */
    private static final Pattern ENDING =
            Pattern.compile("(은|는|이|가|을|를|도|로|에|랑|이랑|인가요|있나요|있어요|있음|예요|에요|이에요|인지|이요|요|되나요|돼요)$");

    record Found(Story story, List<String> words) {}

    private AiAnswerFinder() {}

    static boolean isQuestion(String text) {
        // "ㅋㅋㅋ 추위담당 접수"처럼 웃으며 던진 말에 "추위"가 들었다고 답하지 않는다.
        return QUESTION.matcher(text).find()
                || !LAUGH.matcher(text).find() && asksAboutProduct(text);
    }

    /** 가격, 크기, 배송처럼 옷을 사려는 사람이 묻는 것이 들었는지. */
    static boolean asksAboutProduct(String text) {
        return ASKING.keySet().stream().anyMatch(said -> said.matcher(text).find());
    }

    /**
     * @param mentioned 글에서 이름을 말한 상품. 없으면 {@code null}이다
     * @param current 지금 소개하는 상품
     */
    static Optional<Found> find(String text, List<Story> stories, Long mentioned, Long current) {
        // 한 가지를 뜻하는 말들을 한 묶음으로 본다. 비슷한말을 많이 적어 둔 이야기가 앞서지 않는다.
        List<List<String>> asked = new ArrayList<>();
        ASKING.forEach((said, written) -> {
            if (said.matcher(text).find()) {
                asked.add(written);
            }
        });
        // "크기 얼마에요?"의 얼마는 가격이 아니다. 다른 것을 함께 물었으면 그것에 답한다.
        if (asked.size() > 1 && !SAYS_PRICE.matcher(text).find()) {
            asked.remove(PRICE);
        }
        if (mentioned == null && COMPARE.matcher(text).find() && !ONE_THING.matcher(text).find()) {
            asked.removeIf(words -> !words.equals(List.of(COMPARING)));
        }
        if (asked.isEmpty()) {
            nouns(text).forEach(noun -> asked.add(List.of(noun)));
        }
        Long about = mentioned != null ? mentioned : current;
        return stories.stream()
                .filter(story ->
                        mentioned == null
                                || story.productId() == null
                                || mentioned.equals(story.productId()))
                .filter(story -> score(story, asked) >= 1)
                .max(
                        Comparator.comparingDouble(story ->
                                score(story, asked)
                                        + (about != null && about.equals(story.productId())
                                                ? 2
                                                : 0)))
                .map(story -> new Found(story, asked.stream().flatMap(List::stream).toList()));
    }

    private static double score(Story story, List<List<String>> asked) {
        double score = 0;
        for (List<String> words : asked) {
            score += has(story.topic(), words) ? 3 : 0;
            score += has(String.join(" ", story.when()), words) ? 2 : 0;
            score += has(String.join(" ", story.facts()), words) ? 1 : 0;
            score += has(String.join(" ", story.examples()), words) ? 1 : 0;
        }
        return score;
    }

    private static boolean has(String text, List<String> words) {
        return words.stream().anyMatch(text::contains);
    }

    /** 글에서 무엇을 묻는지 알려 주는 말. */
    static List<String> nouns(String text) {
        List<String> nouns = new ArrayList<>();
        for (String word : text.split("[^가-힣A-Za-z0-9]+")) {
            String noun = ENDING.matcher(word).replaceFirst("");
            if (noun.length() >= 2
                    && !COMMON.contains(noun)
                    && !COMMON.contains(noun.substring(0, 2))) {
                nouns.add(noun);
            }
        }
        return nouns;
    }
}
