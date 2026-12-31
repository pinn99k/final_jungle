package com.tcomuse.ailine;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 규칙들이 함께 쓰는 말꼴. */
final class Wording {

    static final Pattern CLAUSE_END =
            Pattern.compile("(?<=[.!?~…]|(?<!필)요|[가-힣]다|죠|(?<!재|최|인디)고|며|지만|는데|은데|인데|니까|니깐)\\s+");
    // 아니라는 말은 바로 뒤에 있을 때만 그 값의 것이다.
    static final int NEAR = 16;
    static final Pattern LINKED =
            Pattern.compile("(?:이고|하고|(?<!에)서|라|이며|는데|지만|니까)\\s|,|[.!?~…]\\s");
    static final Pattern NEGATED =
            Pattern.compile(
                    "아니|아녜|아닌|아닙|아님|아닐|않|없|안\\s*(?:돼|되|된|됩|들|나|써|쓰|해|하|맞|있)|(?<![가-힣])안\\s+(?!쪽|에)|못|말고|(?<=지\\s?)말|대신|제외|빼고|불가|마세|마시고|피하|피해|금지|삼가");
    static final Pattern NOT_SAID =
            Pattern.compile(
                    "인가요|이냐|냐고|[인신]\\s*분|냐는|일까|인지|(?<![끝만신빛어이가]\\s?)나요|까요|는지|물어|물으|여쭤|문의|궁금|찾으시|찾는|원하시|보다|처럼|같은|(?<=\\S)같이|느낌|못지않|라면|으면");
    // "끝나요", "늘어나요"는 묻는 말이 아니다.
    static final Pattern ASKING = Pattern.compile("\\?|까요|(?<![끝만신빛어이가]\\s?)나요|인가요");
    static final Pattern COLOR_TALK = Pattern.compile("색|컬러");
    static final Pattern SIZE_TALK = Pattern.compile("사이즈|크기|치수");

    /** 앞의 물음에 그렇다고 하는 말. "식세기요? 네, 돌리셔도 돼요" */
    static final Pattern YES = Pattern.compile("\\s*(?:네|예|넵|그럼요|물론|당연|맞아|맞습)(?![가-힣]*\\s*번)");

    static final Pattern THERE_IS = Pattern.compile("있어|있습니다|있고|있으니|있거든|있는|있죠|(?<!안\\s?)(?:남았|남아)");
    static final Pattern LETTER_SIZE =
            Pattern.compile(
                    "(?<![a-z0-9가-힣-])(?:xs|s|m|l|xl|2xl|3xl|xxl|xxxl|free)(?![a-z0-9-]|\\s*(?:자|라인|극|코|당))"
                            + "|(?<![가-힣])(?:엑스\\s?스몰|스몰|미디[움엄]|투\\s?엑스\\s?라지|투엑스엘|엑스\\s?라지|엑스엘|라지|프리\\s?사이즈)|(?<![가-힣])(?:에스|엠|엘)(?=\\s*사이즈)");
    static final Pattern JOSA = Pattern.compile("(?<=.)(?:은|는|이|가|도|만|의|을|를)$");

    private Wording() {}

    /** 이 자리를 둘러싼, 쉼표와 쉼표 사이의 말 */
    static String betweenCommas(String text, int at) {
        return text.substring(text.lastIndexOf(',', at - 1) + 1, at)
                + upToComma(text.substring(at));
    }

    static String upToComma(String text) {
        return text.split("[,.]", 2)[0];
    }

    /** 바로 뒤의 말. 다른 이야기로 이어지면 거기서 자르되, "아니라"와 "아니고"는 남긴다. */
    static String near(String after) {
        String near = after.substring(0, Math.min(NEAR, after.length()));
        Matcher linked = LINKED.matcher(near);
        return linked.find() ? near.substring(0, linked.end()) : near;
    }
}
