package com.tcomuse.chat;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 채팅에 쓴 전화번호와 주소를 {@code *}로 바꾼다(R-415, 결정 #207).
 *
 * <p>가격, 수량, 상품 번호까지 가리면 물건을 두고 이야기할 수 없다. 그래서 확실한 모양만 가리고, 헷갈리는 것은 그대로 둔다. 놓치는 모양은 결정 #207에 적었다.
 */
final class PersonalInfo {

    private static final String GAP = "[\\s.,/()\\-–—·_~ㅡ]{0,3}";

    // 010 뒤에 여덟 자리. 가격과 수량은 0으로 시작하지 않는다. 더 긴 번호(송장)의 일부이면 가리지 않는다.
    private static final Pattern MOBILE =
            Pattern.compile(
                    "(?<![0-9])(?<hide>(?:010|\\+?82"
                            + GAP
                            + "0?"
                            + GAP
                            + "10)"
                            + GAP
                            + "[0-9]{4}"
                            + GAP
                            + "[0-9]{4})(?![0-9])");

    // 지역 번호, 인터넷 전화(070), 안심번호(050X). '옵션 02 100 2000원'과 헷갈리지 않게, 지역 번호 뒤에 줄표나 점, 괄호가 있을 때만 본다.
    private static final Pattern LANDLINE =
            Pattern.compile(
                    "(?<![0-9A-Za-z\\-])(?<hide>(?:02|0[3-6][1-5]|070|050[0-9])\\s?[.)\\-–—]\\s?"
                            + "[0-9]{3,4}[\\s.\\-–—]{0,3}[0-9]{4})(?![0-9])");

    // "역시 바로 2개"도 '시'와 '로'로 끝난다. 그래서 시·도 이름이나 이름만으로 알 수 있는 시에서 시작하는 것만 본다.
    private static final String REGION =
            "(?<![가-힣])(?:"
                    + "(?:서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주"
                    + "|충청[남북]|전라[남북]|경상[남북])(?:특별자치시|특별자치도|특별시|광역시|시|도)?"
                    + "(?:\\s*[가-힣]{1,6}[시군구읍면]){1,4}?"
                    + "|(?:세종(?:특별자치)?시|제주시|서귀포시)(?:\\s*[가-힣]{1,6}[읍면])?)";
    private static final String NUMBER = "\\s*(?:산\\s*|지하\\s*)?[0-9]{1,5}(?:-[0-9]{1,4})?";
    // "배송비로 3000"처럼 길 이름이 아닌 것이 분명한 말은 뺀다.
    private static final String ROAD =
            "(?![가-힣]{0,9}(?:으로|추가로|택배로|배송비로)|(?:바로|따로|별로|가로|세로)\\s)"
                    + "[가-힣0-9]{1,12}(?:로|길)(?:\\s*[0-9]{1,4}(?:번|[가-힣])?길)?";
    private static final String TOWN =
            "(?:[가-힣]{1,6}[0-9]{0,2}동|[가-힣]{1,6}[0-9]가|(?<=[읍면]\\s{0,2})[가-힣]{1,6}리)";
    // "강남구 매장으로 2시까지", "택배로 3일"의 숫자는 번지가 아니다. 뒤에 오는 말로 가린다.
    private static final String END = "(?:\\s*번지|(?=$|[\\s,()!?]|\\.(?![0-9])|입|이|예|인데|요|으로|로|에))";
    private static final String UNIT = "[0-9A-Za-z]{1,4}동\\s*[0-9]{1,4}호(?!선|기|점|차)";

    // 시·군·구까지는 남긴다. 그것만으로는 어디 사는지 알 수 없고, "제주시도 배송돼요?" 같은 이야기에 필요하다.
    private static final Pattern ADDRESS =
            Pattern.compile(
                    REGION
                            + "\\s*(?<hide>(?:"
                            + ROAD
                            + "|"
                            + TOWN
                            + ")"
                            + NUMBER
                            + END
                            + "(?:,?\\s*(?:"
                            + UNIT
                            + "|[0-9]{1,4}(?:호|층)))?)");

    // 시·도 없이 "테헤란로 123 101동 1203호"나 "101동 1203호"만 쓴 것.
    private static final Pattern APARTMENT =
            Pattern.compile(
                    "(?<hide>(?:"
                            + ROAD
                            + "\\s*[0-9]{1,5}(?:-[0-9]{1,4})?,?\\s+)?(?<![0-9A-Za-z])"
                            + UNIT
                            + ")");

    private static final List<Pattern> SURE = List.of(MOBILE, LANDLINE, ADDRESS, APARTMENT);
    private static final Pattern LETTER = Pattern.compile("[0-9A-Za-z가-힣]");

    private PersonalInfo() {}

    /** 글자 수는 그대로다. 저장할 수 있는 길이를 넘지 않는다. */
    static String mask(String text) {
        String masked = text;
        for (Pattern pattern : SURE) {
            masked = pattern.matcher(masked).replaceAll(PersonalInfo::hide);
        }
        return masked;
    }

    private static String hide(MatchResult found) {
        String kept = found.group().substring(0, found.start("hide") - found.start());
        return Matcher.quoteReplacement(kept + LETTER.matcher(found.group("hide")).replaceAll("*"));
    }
}
