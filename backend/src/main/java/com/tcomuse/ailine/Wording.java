package com.tcomuse.ailine;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 규칙들이 함께 쓰는 말꼴. */
final class Wording {

    static final Pattern CLAUSE_END =
            Pattern.compile(
                    "(?<=[.!?~…]|(?<!필)요|[가-힣]다|죠|(?<!재|최|인디|(?:걱정|부담|고민)[가-힣 ]{0,12})고|며|지만|는데|은데|인데|니까|니깐)\\s+");
    // 아니라는 말은 바로 뒤에 있을 때만 그 값의 것이다.
    static final int NEAR = 16;
    static final Pattern LINKED =
            Pattern.compile("(?:이고|하고|(?<!에)서|라|이며|[는한]데|지만|니까)\\s|면\\s(?!안|못|큰일)|,|[.!?~…]\\s");
    static final Pattern NEGATED =
            Pattern.compile(
                    "아니|아녜|아닌|아닙|아님|아닐|않|없|안\\s*(?:돼|되|된|됩|들|나|써|쓰|해|하|맞|있)|(?<![가-힣])안\\s+(?!쪽|에)|못|말고|(?<=지\\s?)말|대신|제외|빼고|불가|마세|마시고|피하|피해|금지|삼가");
    // "걱정 없어요", "흔치 않아요"의 아니라는 말은 앞에 말한 값의 것이 아니다.
    private static final Pattern OTHER_DENIED =
            Pattern.compile(
                    "(?:(?:불편|손해|후회|상관|이유|까닭|의심|말할\\s*것|더할\\s*나위)[가-힣]{0,2}\\s*(?:없|안|않|아니)"
                            // "걱정하지 말고 넣으세요", "부담 갖지 마시고 쓰세요", "고민할 필요 없이"
                            + "|(?:걱정|부담|고민|문제)[가-힣]{0,2}\\s*(?:(?:하나|전혀|할|될|필요|것|하지|갖지|가지지|느끼지)\\s*)*(?:없|안|않|아니|마세요|말\\s)"
                            + "|(?:걱정|부담|고민|문제)[가-힣 ]{0,12}?(?:없이|고)(?=\\s)"
                            + "|이만한\\s*[가-힣]+\\s*없|끄떡\\s*없|(?:안|못)\\s*[가-힣]+\\s*(?:까닭|이유)[가-힣]?\\s*없|아니면\\s[^.!?]*"
                            + "|(?:흔하지|흔치|비싸지|아깝지|어렵지|나쁘지|늦지|부럽지|망설이지)[는도]?\\s*(?:않|마|말))");
    static final Pattern NOT_SAID =
            Pattern.compile(
                    "인가요|이냐|냐고|[인신]\\s*분|냐는|일까|인지|(?<![끝만신빛어이가안]\\s?)나요|까요|는지|물어|물으|여쭤|문의|궁금|찾으시|찾는|원하시|보다|처럼|같은|(?<=\\S)같이|느낌|못지않|라면|으면");
    // "끝나요", "늘어나요"는 묻는 말이 아니다.
    static final Pattern ASKING = Pattern.compile("\\?|까요|(?<![끝만신빛어이가안]\\s?)나요|인가요");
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

    /** 앞에 말한 값에 이어지는 말만 남긴다. */
    static String aboutIt(String after) {
        return OTHER_DENIED.matcher(after).replaceAll(" ");
    }
}
