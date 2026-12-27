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

    // "면 80% 폴리 20%"는 소재마다 나눈다. "울 100%처럼"은 나누면 '처럼'을 놓친다.
    private static final Pattern CLAUSE_END = Pattern.compile("[,/·;]|(?<=%)\\s");

    /** 우리말은 아니라는 말이 뒤에 온다. 여기까지 나온 태그는 아니라고 적은 것이다. */
    private static final Pattern DENIAL =
            Pattern.compile(
                    // "방수뿐 아니라", "비 걱정 없는", "물에 젖지 않는"은 좋다는 말이다.
                    "(?<!뿐만? ?|피)아[니닌닙님닐녜]"
                            + "|(?<!(?:걱정|부담|상관|빈틈|틀림|변함|손색|끊김|끝|냄새|먼지|보풀|구김|깨짐|흔들림|끈적임)[이은도]? ?)없"
                            + "|(?<!(?:젖|새|스며들|미끄러지|벗겨지|구겨지|늘어나|변하|끊기|춥|덥|답답하|아프|불편하|무겁|부담스럽|미끄럽|따갑|뭉치)지[는도]? ?)않"
                            + // "편안한", "집안 한쪽"의 '안'은 아니라는 말이 아니다.
                            "|(?:(?<![편불보제미평동])안|(?<![가-힣])안 )[되돼된될됨됩하한할함합해했맞어들]"
                            + "|(?<!잘)못 ?[하한할함합해했쓰써씀입신]"
                            + "|불가(?!피)|금지|품절|제외|대신|삼가|피하|(?<![가-힣])약[하해한합함]|(?:성|효과|기능)[이은는가]? ?낮|피해 ?주|지 ?(?:마세요|마십시오|마시오|말 ?것|말아)"
                            + "|비방수|미(?:지원|적용|포함|처리|제공|해당|탑재|함유|장착|사용)"
                            + "|(?<![0-9.])0 ?%"
                            // "가죽 X", "방수(X)". 가로세로의 "40 x 30"은 끝에 오지 않는다.
                            + "|(?<![\\p{L}\\p{N}])(?:[xX×✕✗]|[nN][oO]?)[ )]*$");

    /** 이 말이 있는 토막은 상품이 어떻다는 말이 아니다. "방수 스프레이를 뿌려 주세요", "겨울에는 추워요". */
    private static final Pattern NOT_A_CLAIM =
            Pattern.compile(
                    "세요|십시오|바랍|주의|상담|위험|경고|별도|별매|추워|더워|기에는"
                            // 소재가 아니라 겉면을 말한다.
                            + "|(?:쪽|(?<![가-힣])(?:한|양|앞|뒤|뒷|윗|옆|바닥)) ?면(?! ?(?:소재|혼방|[0-9]))");

    private static final String LEATHER = "((?:천연 ?|소)?가죽|레더)";
    private static final String CLOTH = "(캐시미어|모직|양모|울|코튼|면)";

    /** 그 소재를 흉내 낸 것이다. "면 프린트 티셔츠"는 진짜 면이라 가죽과 따로 적는다. */
    private static final Pattern IMITATION =
            Pattern.compile(
                    ("(?:인조|합성|에코|비건|페이크|모조|식물성|비닐|(?i:pvc|pu)) ?" + LEATHER)
                            + ("|(?:인조|합성|페이크|모조) ?" + CLOTH)
                            + ("|" + LEATHER)
                            + "의? ?(?:느낌|스타일|무늬|같|처럼|질감|터치|텍스[처쳐]|프린트|패턴|룩|풍|대체)"
                            + ("|(?<![가-힣])" + CLOTH)
                            + "(?: ?100 ?%)?의? ?(?:느낌|같|처럼|질감|터치|대체)");

    private static final Pattern MATERIAL =
            Pattern.compile(LEATHER + "|(?<![가-힣])" + CLOTH + "(?!접)|스웨이드|소재|원단");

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
                boolean listed = !text.contains(" ") || words.contains(squeeze(text));
                if (listed && !deniedNext.isEmpty() && isMaterial(text) == isMaterial(deniedNext)) {
                    clauses.addFirst(new ProductClause(text, "", text));
                    continue;
                }
                ProductClause clause = of(text, denialEnd(text, negatives));
                clauses.addFirst(clause);
                deniedNext = CARE.matcher(text).find() ? "" : clause.denied();
            }
            all.addAll(clauses);
        }
        return all;
    }

    // "소가죽, 방수 불가"의 '불가'는 소가죽과 상관없다.
    private static boolean isMaterial(String text) {
        return MATERIAL.matcher(text).find();
    }

    private static ProductClause of(String text, int denialEnd) {
        StringBuilder denied = new StringBuilder(text.substring(0, denialEnd));
        String rest = text.substring(denialEnd);
        Matcher imitation = IMITATION.matcher(rest);
        while (imitation.find()) {
            for (int group = 1; group <= imitation.groupCount(); group++) {
                if (imitation.group(group) != null) {
                    denied.append(' ').append(imitation.group(group));
                }
            }
        }
        boolean claims = !NOT_A_CLAIM.matcher(text).find();
        return new ProductClause(
                text, claims ? imitation.replaceAll(" ") : "", denied.toString().strip());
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
