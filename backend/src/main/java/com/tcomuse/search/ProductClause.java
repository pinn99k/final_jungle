package com.tcomuse.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 상품 글의 한 토막. "방수는 안 됩니다"처럼 아니라고 적은 곳은 {@code denied}로, 믿고 태그를 읽어도 되는 곳은 {@code claimed}로 나눈다.
 *
 * <p>아니라는 말은 끝없이 많아 다 알아볼 수 없다. 헷갈리면 믿지 않는 쪽으로 자른다. 태그를 하나 덜 추천하는 것보다 방수가 아닌 가방에 방수를 추천하는 것이 나쁘다.
 */
record ProductClause(String text, String claimed, String denied) {

    private static final Pattern SENTENCE_END = Pattern.compile("[\\n!?]|\\.(?![0-9])");

    /** 까닭을 말하는 끝말. "순면이라 자극이 없어요"의 '없어요'는 순면과 상관없다. */
    private static final String REASON = "(?:이라|라서|여서|%라)";

    private static final Pattern REASON_END = Pattern.compile(REASON + "$");

    // "방수 X 발수 O"
    private static final String MARK = "[가-힣] ?[oOxX○⭕×✕✗❌]";

    private static final Pattern CLAUSE_END =
            Pattern.compile(
                    "[,/·;]"
                            // "면 80% 폴리 20%"는 소재마다 나눈다. "울 100%처럼"은 나누면 '처럼'을 놓친다.
                            + "|(?<=%)\\s"
                            // "가죽이라 할 수 없습니다"는 까닭이 아니라 가죽이 아니라는 말이다.
                            + ("|(?<=" + REASON)
                            + ")\\s(?!하기|하긴|할 ?수|보기|보긴|볼 ?수|부르기|말하기)"
                            + ("|(?<=" + MARK + ")\\s+(?=[가-힣]*" + MARK + "(?:\\s|$))"));

    /** 우리말은 아니라는 말이 뒤에 온다. 여기까지 나온 태그는 아니라고 적은 것이다. */
    private static final Pattern DENIAL =
            Pattern.compile(
                    // "방수뿐 아니라", "비 걱정 없는", "물에 젖지 않는"은 좋다는 말이다.
                    "(?<!뿐만? ?|피)아[니닌닙님닐녜]"
                            + "|(?<!(?:걱정|부담|상관|빈틈|틀림|변함|손색|끊김|끝|냄새|먼지|보풀|구김|깨짐|흔들림|끈적임)[이은도]? ?)없"
                            + "|(?<!(?:젖|새|스며들|미끄러지|벗겨지|구겨지|늘어나|변하|끊기|춥|덥|답답하|아프|불편하|무겁|부담스럽|미끄럽|따갑|뭉치)지[는도]? ?)않"
                            // "편안한", "집안 한쪽"의 '안'은 아니라는 말이 아니다.
                            + "|(?:(?<![편불보제미평동])안|(?<![가-힣])안 )[되돼된될됨됩하한할함합해했맞어들]"
                            + "|(?<!잘)못 ?[하한할함합해했쓰써씀입신]|어[렵려]"
                            + "|불가(?!피)|부적합|비추천|금지|품절|제외|대신|삼가|피하|피해 ?주|뺐|뺀|빠[진져졌]|삭제"
                            + "|지 ?(?:마세요|마십시오|마시오|말 ?것|말아)"
                            + "|(?<![가-힣])약[하해한합함]|(?:성|효과|기능)[이은는가]? ?낮"
                            + "|비방수|(?:미|(?<![가-힣])미 )(?:지원|적용|포함|처리|제공|해당|탑재|함유|장착|사용)"
                            + "|(?<![0-9.])0 ?(?:%|퍼센트)"
                            // "가죽 X", "방수(X)". 가로세로의 "40 x 30"은 끝에 오지 않는다.
                            + "|(?<![\\p{L}\\p{N}])(?:[xX×✕✗❌]|[nN][oO]?)[ )]*(?:입니다|임)?$");

    /** "지원하지 않는 기능: 방수, 방풍"은 뒤에 적은 것이 모두 아니라는 말이다. */
    private static final Pattern DENIED_LIST =
            Pattern.compile(
                    "^\\s*(?:(?:지원|제공|포함)[하되]지 ?않는|없는|안 ?되는|불가능?한?|미지원|미포함|제외)"
                            + " ?(?:기능|사항|항목|것)? ?[:：](.*)");

    /** 이 말이 있는 토막은 상품이 어떻다는 말이 아니다. "방수 스프레이를 뿌려 주세요", "겨울에는 추워요". */
    private static final Pattern NOT_A_CLAIM =
            Pattern.compile(
                    "세요|십시오|바랍|(?<![가-힣])주의(?![가-힣&&[^하해가를사]])|상담(?![원사실])|위험|경고(?!등)|별도|별매"
                            + "|필요하[면시]|추워|더워|기에는|기엔|(?:얇|추|더)을? ?수 있");

    /** 지우고 읽을 말. "양면", "한쪽 면"은 소재가 아니라 겉면이고, "방수뿐 아니라"는 방수가 맞다는 말이다. */
    private static final Pattern IGNORED =
            Pattern.compile(
                    "(?:쪽|(?<![가-힣])(?:한|양|앞|뒤|뒷|윗|옆|바닥)) ?면(?! ?(?:소재|혼방|[0-9]))"
                            + "|뿐만? ?아니라|이라서?$");

    private static final String LEATHER = "((?:천연 ?|소)?가죽|레더)";
    private static final String CLOTH = "(캐시미어|모직|양모|울|코튼|순?면)";
    private static final String FAKE = "인조|합성|비건|페이크|모조|신세틱|레자|(?:폴리)?우레탄";

    /** 그 소재를 흉내 낸 것이다. "면 프린트 티셔츠"는 진짜 면이라 가죽과 따로 적는다. */
    private static final Pattern IMITATION =
            Pattern.compile(
                    // "인조 양가죽", "비건 통가죽"처럼 사이에 다른 말이 낀다.
                    ("(?:(?:" + FAKE + ")(?: ?(?!고무|피혁)[가-힣]{1,4})??")
                            + "|에코|식물성|비닐|실리콘|선인장|버섯|한지|마이크로 ?화이버|(?i:pvc|pu|fake|faux)) ?"
                            + LEATHER
                            // "가죽(PU)"
                            + ("|" + LEATHER + " ?[(]? ?(?:(?i:pu|pvc)(?![a-zA-Z])|")
                            + ("(?:" + FAKE + ")(?! ?(?:가죽|레더|고무)))")
                            + ("|" + LEATHER)
                            + "[의과와]? ?(?:느낌|스타일|무늬|같|처럼|비슷|유사|질감|재질감|터치|텍스[처쳐]|프린트|패턴|룩|풍"
                            + "|모양|라이크(?!라)|대체|대용(?!량)|프리(?!미엄|사이즈))"
                            + ("|(?:인조|합성|페이크|모조) ?" + CLOTH)
                            + ("|(?<![가-힣])" + CLOTH)
                            + "(?: ?100 ?%)?[의과와]? ?(?:느낌|같|처럼|비슷|질감|터치|라이크(?!라)|감촉의|촉감의|대체)"
                            // "No 방수"
                            + "|(?<![\\p{L}\\p{N}])(?i:no|non) ([가-힣]+)");

    private static final Pattern MATERIAL =
            Pattern.compile(LEATHER + "|(?<![가-힣])" + CLOTH + "(?!접)|스웨이드|소재|원단");

    /** 부속품, 흠, 쓰는 법을 말한다. "접이식, 컵홀더 없음"은 앞의 것까지 아니라는 말이 아니다. */
    private static final Pattern SIDE_NOTE = Pattern.compile("없|미 ?포함|사용");

    private static final Pattern PROPERTY = Pattern.compile("기능|효과|성능|처리|가공|방[풍한진염]|발수|투습");

    // 빨 수 없다는 말은 앞에 나열한 소재나 성질과 상관없다.
    private static final Pattern CARE = Pattern.compile("세탁|다림질|건조기|드라이|표백|탈수|세척기|전자레인지|교환|반품|환불");

    /**
     * @param field 한 칸에 적은 글
     * @param words 사전에 있는 말. "두껍지 않은"처럼 아니라는 말까지 한 낱말인 것을 알아본다
     */
    static List<ProductClause> split(String field, Set<String> words) {
        List<String> negatives =
                words.stream().filter(word -> word.contains("않") || word.contains("없")).toList();
        List<ProductClause> all = new ArrayList<>();
        for (String sentence : SENTENCE_END.split(field)) {
            Matcher list = DENIED_LIST.matcher(sentence);
            if (list.matches()) {
                all.add(new ProductClause(sentence.strip(), "", list.group(1).strip()));
                continue;
            }
            List<String> texts =
                    CLAUSE_END
                            .splitAsStream(sentence)
                            .map(String::strip)
                            .filter(text -> !text.isEmpty())
                            .toList();
            List<ProductClause> clauses = new ArrayList<>();
            // "방수, 방풍은 안 됩니다"의 '안 됩니다'는 앞에 낱말로 늘어놓은 것에도 걸린다.
            String deniedNext = "";
            for (String text : texts.reversed()) {
                if (!deniedNext.isEmpty()
                        && isListed(text, words)
                        && isMaterial(text) == isMaterial(deniedNext)) {
                    clauses.addFirst(new ProductClause(text, "", text));
                    continue;
                }
                int end = denialEnd(text, negatives);
                clauses.addFirst(of(text, end));
                deniedNext = coversList(text, words) ? text.substring(0, end) : "";
            }
            all.addAll(clauses);
        }
        return all;
    }

    /** "방수", "생활 방수", "완전 방수"처럼 낱말만 적었다. */
    private static boolean isListed(String text, Set<String> words) {
        if (REASON_END.matcher(text).find()) {
            return false;
        }
        String[] tokens = SentenceParser.tidy(text).split(" ");
        return tokens.length == 1
                || words.contains(squeeze(text))
                || tokens.length == 2 && words.contains(tokens[1]);
    }

    private static boolean coversList(String text, Set<String> words) {
        return !CARE.matcher(text).find()
                && (!SIDE_NOTE.matcher(text).find()
                        || PROPERTY.matcher(text).find()
                        // "방수, 노이즈캔슬링 없음"
                        || words.contains(SentenceParser.tidy(text).split(" ")[0])
                        || isMaterial(text));
    }

    // "소가죽, 방수 불가"의 '불가'는 소가죽과 상관없다.
    private static boolean isMaterial(String text) {
        return MATERIAL.matcher(text).find();
    }

    private static ProductClause of(String text, int denialEnd) {
        StringBuilder denied = new StringBuilder(text.substring(0, denialEnd));
        Matcher imitation = IMITATION.matcher(text.substring(denialEnd));
        while (imitation.find()) {
            for (int group = 1; group <= imitation.groupCount(); group++) {
                if (imitation.group(group) != null) {
                    denied.append(' ').append(imitation.group(group));
                }
            }
        }
        String claimed = IGNORED.matcher(imitation.replaceAll(" ")).replaceAll(" ");
        return new ProductClause(
                text, NOT_A_CLAIM.matcher(text).find() ? "" : claimed, denied.toString().strip());
    }

    /** 마지막으로 아니라고 한 자리의 끝. 없으면 0. */
    private static int denialEnd(String text, List<String> negatives) {
        String all = squeeze(text);
        int end = 0;
        Matcher denial = DENIAL.matcher(text);
        while (denial.find()) {
            int at = squeeze(text.substring(0, denial.start())).length();
            if (negatives.stream().noneMatch(word -> covers(all, word, at))) {
                end = denial.end();
            }
        }
        return end;
    }

    /** "두껍지 않은", "선 없는"은 사전에 있는 낱말이다. 그 낱말의 가운데이면 아니라는 말이 아니다. */
    private static boolean covers(String all, String word, int at) {
        int start = all.indexOf(word, Math.max(0, at - word.length() + 1));
        return start >= 0 && start < at;
    }

    private static String squeeze(String text) {
        return SentenceParser.tidy(text).replace(" ", "");
    }
}
