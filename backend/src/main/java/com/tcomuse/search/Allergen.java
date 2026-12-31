package com.tcomuse.search;

import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 손님이 먹으면 안 되는 재료.
 *
 * <p>법으로 꼭 적게 하는 것(식품 등의 표시·광고에 관한 법률 시행규칙 별표 2)에 견과류, 생선처럼 묶어 말하는 것을 더했다. 헷갈리면 넓게 본다. 먹어도 되는 것을 빼는
 * 것보다 먹으면 안 되는 것을 보여 주는 것이 나쁘다. "호두 알레르기"에 "견과류 함유"만 적은 상품도 뺀다.
 *
 * @param name 손님에게 보이는 이름
 * @param written 상품에 이렇게 적혀 있으면 들어 있을 수 있다고 보는 정규식. PostgreSQL이 읽는다
 */
record Allergen(String name, String written) {

    private record Entry(Allergen allergen, List<String> asked) {}

    /** 알레르기를 말하는 말. 적는 법이 여럿이다. */
    static final List<String> ALLERGY = List.of("알레르기", "알러지", "알레지", "앨러지", "알르레기", "알러르기");

    /** 손님에게 보이는 이름과 다르지만 흔히 재료를 부르는 말. */
    private static final List<String> COMMON_NAMES = List.of("계란", "밀가루", "콩", "조개", "견과");

    private static final String NUT = "견과|(?<!도)넛|(?<!도)너[트츠]";
    private static final String PEANUT = "땅콩|피넛|낙화생|peanut";
    private static final String WALNUT = "호두|호도|월넛|walnut";
    private static final String ALMOND = "아몬드|마지팬|almond";
    private static final String PINE_NUT = "(?<![가-힣])잣|잣가루|실백";
    private static final String CASHEW = "캐슈|cashew";
    private static final String PISTACHIO = "피스타치오|pistachio";
    private static final String MACADAMIA = "마카다미아|macadamia";
    private static final String HAZELNUT = "헤이즐|헤즐|개암|잔두야|hazelnut";
    private static final String PECAN = "피칸|pecan";

    private static final String MILK =
            "우유|원유|분유|연유|유청|유당|유크림|유단백|유제품|유가공|유고형|유지방|락토|카제인|카세인|치즈|요거트|요구르트|요플레"
                    + "|크림치즈|(?:생|휘핑 ?|사워|유)크림|커스터드|발효유|산양유|크림(?=빵|파스타|스파게티|스프|수프|소스)|마스카포네|모차렐라|모짜렐라"
                    // 카카오버터, 땅콩버터와 밀크씨슬에는 우유가 없다.
                    + "|(?<!카카오|코코아|시어|땅콩|피넛|아몬드)버터|밀크(?!씨슬|시슬)|(?<![a-z])milk(?! ?thistle)";
    private static final String EGG =
            "달걀|계란|알류|난류|액란|난백|난황|전란|메추리알|[유무]정란|반숙란|훈제란|구운란|맥반석란|노른자|흰자|마요|커스터드|카스[테텔]라|머랭|에그|(?<![a-z])egg";
    private static final String WHEAT =
            "밀가루|통밀|호밀|소맥|우리밀|(?<!무)글루텐(?! ?(?:프리|free|없|무첨가))|듀럼|세몰리나|밀단백|밀전분|밀쌀|[강중박]력분|빵가루|부침가루|튀김가루|간장|고추장|춘장"
                    + "|(?<![가-힣])밀(?=[이은을과류]?(?![가-힣])|함유|포함|추출|배아|기울|효소)|(?:국산|국내산|유기농) ?밀(?![봉폐크])|맥분|카무트|스펠트|쿠스쿠스|wheat|gluten(?!.free)";
    private static final String SOY =
            "대두|두부|두유|유부|간장|된장|고추장|쌈장|춘장|청국장|낫토|레시틴|서리태|(?<![땅홍킹])콩(?!페|포트|피)|soy";
    private static final String SHRIMP = "새우|대하(?![가-힣])|쉬림프|크릴|shrimp";
    private static final String CRAB =
            "게살|꽃게|대게|홍게|참게|크랩|게장|맛살|(?<![a-z])crab"
                    // "먹는 게 좋아요"의 '게'가 아니라 "밀, 게, 새우 함유"의 '게'만 본다.
                    + "|(?<![가-힣])게(?= ?(?:[,)·/\"]|함유|포함|추출|엑기스|농축|알레르기|들어))|[,(·/] ?게(?![가-힣])";
    private static final String CRUSTACEAN = "갑각류|랍스터|로브스터|바닷가재|가재";
    private static final String SHELLFISH =
            "조개|패류|바지락|홍합|전복|가리비|꼬막|재첩|키조개|소라(?!색)|골뱅이|우렁|석화|굴소스|굴젓|생굴"
                    + "|(?<![가-힣])굴(?=[이은을과도]?(?![가-힣])|함유|포함|추출|엑기스|농축)";
    private static final String SQUID = "오징어|한치|낙지|문어|[주쭈]꾸미|꼴뚜기|진미채|squid";
    private static final String MACKEREL = "고등어|mackerel";
    private static final String FISH =
            "생선|어류|참치|다랑어|연어|멸치|명태|황태|북어|동태|코다리|노가리|명란|대구[살포탕]|갈치|참조기|굴비|꽁치|삼치|광어|우럭"
                    + "|장어|가자미|정어리|청어|어묵|연육|어육|액젓|가쓰오|쥐포|(?<![a-z])fish";
    private static final String SEAFOOD = "해산물|해물|수산물";
    private static final String PORK =
            "돼지|돈육|돈지|돈[까가]스|돈코츠|한돈|삼겹|목살|항정|족발|보쌈|제육|순대|베이컨|햄(?!버|스)|소시지|소세지|살라미|페퍼로니"
                    + "|하몽|프로슈토|라드(?![가-힣])|젤라틴|pork";
    private static final String CHICKEN = "닭|치킨|계육|삼계|가금류|chicken";
    private static final String BEEF =
            "[소쇠]고기|우육|우지|한우|육우|사골|우골|곰탕|설렁탕|갈비탕|차돌|불고기|소갈비|스테이크|비프|beef";
    private static final String MEAT = "(?<!물)고기|육류|육수|오리고기|훈제오리|양갈비";
    private static final String SULFITE = "아황산|이산화황|와인|sulfite";

    private static final List<Entry> ALL =
            List.of(
                    entry(
                            "견과류",
                            "견과류 견과 너트 넛츠 넛",
                            NUT,
                            PEANUT,
                            WALNUT,
                            ALMOND,
                            PINE_NUT,
                            CASHEW,
                            PISTACHIO,
                            MACADAMIA,
                            HAZELNUT,
                            PECAN),
                    entry("땅콩", "땅콩 피넛 땅콩버터 땅콩잼", NUT, PEANUT),
                    entry("호두", "호두 월넛", NUT, WALNUT),
                    entry("아몬드", "아몬드", NUT, ALMOND),
                    entry("잣", "잣", NUT, PINE_NUT),
                    entry("캐슈넛", "캐슈넛 캐슈너트 캐슈", NUT, CASHEW),
                    entry("피스타치오", "피스타치오", NUT, PISTACHIO),
                    entry("마카다미아", "마카다미아", NUT, MACADAMIA),
                    entry("헤이즐넛", "헤이즐넛 헤즐넛 개암", NUT, HAZELNUT),
                    entry("피칸", "피칸", NUT, PECAN),
                    entry("우유", "우유 유제품 유청 유단백 카제인 치즈 버터 요거트 요구르트 생크림", MILK),
                    entry("달걀", "달걀 계란 알류 난류 난백 난황 메추리알 달걀흰자 계란흰자 노른자 마요네즈", EGG),
                    entry("밀", "밀 밀가루 소맥 통밀 우리밀", WHEAT),
                    entry("글루텐", "글루텐 셀리악", WHEAT, "보리|맥아|귀리|오트"),
                    entry("메밀", "메밀 메밀가루", "메밀|소바|buckwheat"),
                    entry("대두", "대두 콩 두유 두부 메주콩 된장", SOY),
                    entry("갑각류", "갑각류", CRUSTACEAN, SHRIMP, CRAB, SEAFOOD),
                    entry("새우", "새우 새우젓 건새우 대하", CRUSTACEAN, SHRIMP, SEAFOOD),
                    entry("게", "게 꽃게 대게 게장 게살 맛살 게맛살 크랩", CRUSTACEAN, CRAB, SEAFOOD),
                    entry("바닷가재", "바닷가재 랍스터 로브스터 가재", CRUSTACEAN, SEAFOOD),
                    entry("조개류", "조개류 조개 패류 어패류 굴 전복 홍합 바지락 가리비 꼬막", SHELLFISH, SEAFOOD),
                    entry("오징어", "오징어 문어 낙지 쭈꾸미 주꾸미 한치 연체류 연체동물", SQUID, SEAFOOD),
                    entry("고등어", "고등어", MACKEREL, "생선|어류", SEAFOOD),
                    entry("생선", "생선 생선류 어류 물고기 등푸른생선", FISH, MACKEREL, SEAFOOD),
                    entry(
                            "해산물",
                            "해산물 해물 수산물",
                            SEAFOOD,
                            FISH,
                            MACKEREL,
                            SQUID,
                            SHELLFISH,
                            CRUSTACEAN,
                            SHRIMP,
                            CRAB),
                    entry("돼지고기", "돼지고기 돼지 돈육", PORK),
                    entry("닭고기", "닭고기 닭 치킨 계육 닭가슴살 가금류", CHICKEN),
                    entry("소고기", "소고기 쇠고기 우육 한우", BEEF),
                    entry("고기", "고기 육류 육고기", MEAT, PORK, CHICKEN, BEEF),
                    entry("오리고기", "오리고기 오리", "오리(?!지|엔|진|가|온)"),
                    entry("양고기", "양고기", "양고기|양갈비|램[ ,]"),
                    entry("복숭아", "복숭아 천도복숭아 백도 황도", "복숭아|복숭|백도|황도|천도|피치|peach"),
                    entry("토마토", "토마토 케첩 케찹", "토마토|케[첩찹]|tomato"),
                    entry("아황산류", "아황산류 아황산 이산화황 아황산염", SULFITE),
                    entry(
                            "참깨",
                            "참깨 깨 참기름",
                            "참깨|통깨|검은깨|흰깨|깨소금|볶[은음] ?깨|(?<![가-힣])깨(?![가-힣])|참기름|흑임자|타히니|sesame"),
                    entry("들깨", "들깨 들기름", "들깨|들기름"),
                    entry("카카오", "카카오 코코아 초콜릿 초콜렛 초코", "카카오|코코아|초콜[릿렛]|초코|cacao|cocoa|choco"),
                    entry(
                            "과일",
                            "과일 과일류",
                            "과일|과즙|복숭아|사과|(?<![가-힣])배(?![가-힣])|포도|딸기|감귤|(?<![가-힣])귤|오렌지|레몬|라임|자몽"
                                    + "|키위|참다래|망고|바나나|파인애플|멜론|참외|수박|체리|자두|살구|매실|블루베리|베리|무화과|석류|곶감|단감|대추"),
                    entry("배", "배", "(?<![가-힣0-9])배(?![가-힣])|배즙|배농축|서양배"),
                    entry("김", "김", "조미김|구운김|돌김|김밥|김자반|(?<![가-힣])김(?![가-힣])"),
                    entry("키위", "키위 참다래", "키위|다래|kiwi"),
                    entry("옥수수", "옥수수", "옥수수|콘플레이크|팝콘|나초|콘스타치|(?<![a-z])corn"));

    private static final Pattern PARTICLE = Pattern.compile("(?<=.)(?:에게|이나|이랑|랑|[에가이를을은는도와과나])$");

    /** 이름이 그대로 적힌 것만 보면 되는 재료. */
    private static final List<String> PLAIN =
            List.of(
                    ("망고 바나나 파인애플 사과 딸기 포도 오렌지 레몬 자몽 귤 감귤 멜론 참외 수박 체리 자두 살구 매실 석류 무화과 블루베리 코코넛"
                                    + " 오이 당근 셀러리 겨자 버섯 마늘 양파 감자 고구마 호박 시금치 고수 생강 후추 고추 인삼 홍삼 도라지"
                                    + " 팥 보리 귀리 현미 녹두 완두 꿀 벌꿀 프로폴리스 효모 이스트 젤라틴 번데기 미역 다시마"
                                    + " 칠면조 참치 연어 멸치 명태 대구 갈치 장어")
                            .split(" "));

    private static final String ASKED =
            Stream.concat(ALL.stream().flatMap(entry -> entry.asked().stream()), PLAIN.stream())
                    // "저알러지"의 '저'처럼 한 글자는 낱말의 첫머리에 있을 때만 재료다.
                    .map(asked -> asked.length() > 1 ? asked : "(?<![가-힣])" + asked)
                    .collect(Collectors.joining("|", "(?:", ")"));

    private static final Pattern ENDING = Pattern.compile(".*" + ASKED + "[을를은는도]?");

    private static final Pattern GLUED =
            Pattern.compile("(" + ASKED + ")(?=" + String.join("|", ALLERGY) + ")");

    private static final Pattern CANNOT = Pattern.compile("(?:먹을|마실) ?수[가는도]? ?없");

    private static Entry entry(String name, String asked, String... written) {
        return new Entry(new Allergen(name, String.join("|", written)), List.of(asked.split(" ")));
    }

    /** 손님이 말한 재료. "땅콩버터쿠키"처럼 이어 쓴 말이면 그 안의 재료를 모두 준다. 재료로 알아듣지 못하면 비어 있다. */
    static List<Allergen> of(String word) {
        // "키위에 알레르기"처럼 모르는 말에는 조사가 붙어 온다.
        for (String each : List.of(word, PARTICLE.matcher(word).replaceFirst(""))) {
            if (PLAIN.contains(each)) {
                return List.of(named(each));
            }
            List<Allergen> found = find(asked -> asked.equals(each));
            if (!found.isEmpty()) {
                return found;
            }
        }
        return find(asked -> asked.length() > 1 && word.contains(asked));
    }

    private static List<Allergen> find(Predicate<String> isAsked) {
        return ALL.stream()
                .filter(entry -> entry.asked().stream().anyMatch(isAsked))
                .map(Entry::allergen)
                .toList();
    }

    /** 이름이 그대로 적힌 것만 본다. 한 글자는 낱말의 처음이나 끝에 있을 때("팥앙금", "벌꿀")만 맞다. */
    static Allergen named(String word) {
        String plain = word.replace(".", "\\.");
        return new Allergen(
                word, word.length() > 1 ? plain : "(?<![가-힣])%1$s|%1$s(?![가-힣])".formatted(plain));
    }

    /** "우유를", "닭고기"처럼 재료를 부르는 말로 끝나는지. */
    static boolean endsWithOne(String text) {
        return ENDING.matcher(text).matches();
    }

    /** "밀알레르기"처럼 붙여 쓴 것을 띄우고, "먹을 수 없는"을 "못먹는"으로 바꾼다. */
    static String apart(String sentence) {
        return GLUED.matcher(CANNOT.matcher(sentence).replaceAll("못먹")).replaceAll("$1 ");
    }

    /** "두유"나 "초콜릿"이 아니라 "우유", "계란"처럼 재료를 부르는 말인지. */
    static boolean isName(String word) {
        return COMMON_NAMES.contains(word)
                || ALL.stream().anyMatch(entry -> entry.allergen().name().equals(word));
    }

    /** "알레르기"처럼 알레르기를 말하는 말인지. */
    static boolean isAllergy(String word) {
        return ALLERGY.stream().anyMatch(word::startsWith);
    }
}
