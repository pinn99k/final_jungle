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
public final class PersonalInfo {

    // 줄표처럼 보이는 글자가 여럿이고, 숫자 사이에 보이지 않는 글자를 끼우기도 한다.
    private static final String GAP = "[\\s.,:/()\\-‐–—−·_~ㅡ\\p{Cf}]{0,3}";
    // "010 2000 3000원짜리"는 가격이고, "010-1234-5678 원하시면"은 번호다. 줄표로 나눈 것은 가격일 수 없다.
    private static final String NOT_MORE =
            "(?![0-9]|(?<![\\-‐–—−ㅡ]\\s?[0-9]{4,8})\\s?원(?:(?![가-힣])|짜리|이|에|대|씩|으로|정도|인[가데]))";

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
                            + "[0-9]{4})"
                            + NOT_MORE);

    // 지역 번호, 인터넷 전화(070), 안심번호(050X). '옵션 02 100 2000원'과 헷갈리지 않게, 지역 번호 뒤에 줄표나 점, 괄호가 있을 때만 본다.
    private static final Pattern LANDLINE =
            Pattern.compile(
                    "(?<![0-9A-Za-z\\-])(?<hide>(?:02|0[3-6][1-5]|070|050[0-9])(?:\\s?[)\\-–—]\\s?|\\.)"
                            + "[0-9]{3,4}[\\s.\\-–—]{0,3}[0-9]{4})"
                            + NOT_MORE);

    // "역시 바로 2개"도 '시'와 '로'로 끝난다. 그래서 시·도 이름이나 이름만으로 알 수 있는 시에서 시작하는 것만 본다.
    private static final String REGION =
            "(?:"
                    + "(?:서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주"
                    + "|충청[남북]|전라[남북]|경상[남북])(?:특별자치시|특별자치도|특별시|광역시|시|도)?"
                    + "(?:\\s*[가-힣]{1,4}[시군구읍면]){1,3}?"
                    + "|(?:세종(?:(?:특별자치)?시|(?=\\s))|제주시|서귀포시)(?:\\s*[가-힣]{1,4}[읍면])?)";
    // "배송비로 3000", "화이트로 95"처럼 길 이름이 아닌 것이 분명한 말은 뺀다.
    private static final String ROAD =
            "(?![가-힣]{0,9}(?:으로|[이그저]걸로|추가로|별도로|택배로|배송비로|화이트로|아이보리로|베이지로|그레이로|네이비로|카키로|핑크로)"
                    + "|(?:바로|따로|별로|가로|세로)\\s)"
                    + "[가-힣0-9]{1,12}(?:로|길)(?:\\s*[0-9]{1,4}(?:번|[가-힣])?길)?";
    private static final String TOWN =
            "(?:[가-힣]{1,6}[0-9]{0,2}동|[가-힣]{1,6}[0-9]가|(?<=[읍면]\\s{0,2})[가-힣]{1,6}리)";
    // 숫자를 덜 읽어 "2-3일"의 2만 번지로 보는 일이 없게, 한 번 읽은 숫자는 되돌리지 않는다(+).
    private static final String NUMBER = "[0-9]{1,5}+(?:-[0-9]{1,4}+)?+";
    private static final String ALONE =
            "(?:(?:이|을|를|요|에|도|만|면|더)?(?![가-힣])|씩|쯤|정도|까지|동안|이면|이나|이요|이에|예요|입니|만에|짜리|걸려)";
    // 숫자 뒤에 이 말이 오면 번지가 아니라 가격이나 수량이다. "123 장미아파트"의 '장'까지 세는 말로 보지 않게 그 뒤도 본다.
    private static final String PRICE_OR_SIZE =
            "개|켤레|권|만|천|백|만?원|천원|백원|인분|인용|사이즈|프로|퍼센트|키로|킬로|그램|센치|센티|인치";
    // 번지 뒤에 띄어 쓰는 다른 말과 겹친다. "테헤란로 123 병원 앞", "123 일요일에", "123 시간 되면"
    private static final String AMBIGUOUS = "개월|벌|일|시간?|분|초|명|장|쌍|세트|박스|상자|병|봉지?|팩|잔|통|월|년|회|층|퍼";
    private static final String COUNTED =
            "(?:"
                    + PRICE_OR_SIZE
                    + "|"
                    + AMBIGUOUS
                    + ")(?:(?![가-힣])|씩|이|을|를|요(?!일)|은|는|에|까지|정도|쯤|도|만|면|로|예요|입|짜리|밖|걸|주세|보내|더|넘|동안|간)"
                    // 띄어 썼으면 뒤에 붙는 말을 더 좁게 보고, 겹치는 말은 숫자가 두 자리까지일 때만 세는 말로 본다.
                    + "|\\s+(?:"
                    + PRICE_OR_SIZE
                    + ")"
                    + ALONE
                    // "테헤란로 123 사이즈 95"처럼 숫자나 영어가 또 오면 앞의 숫자는 번지다.
                    + "(?!\\s*[0-9A-Za-z])|(?<![0-9]{3}(?:-[0-9]{1,4})?)\\s+(?:"
                    + AMBIGUOUS
                    + ")"
                    + ALONE
                    + "|(?:\\s*(?:kg|cm|mm|ml|%)|[gml])(?![A-Za-z])";
    // "2번 샀어요"와 "테헤란로 123번이요"는 자릿수로 가린다.
    private static final String FEW = "(?<![0-9]{3})(?:번(?!지)|번?길|가|호|도|차|배|등|위|살|주|달|대)";
    private static final String END =
            "(?![0-9]|[:.~][0-9]|,[0-9](?![0-9]{0,3}(?:동|호|층))|(?i:"
                    + COUNTED
                    + ")|"
                    + FEW
                    + ")(?:\\s*번지)?";
    private static final String UNIT = "[0-9A-Za-z]{1,4}동\\s*[0-9]{1,4}호(?!선|기|점|차)";

    // 시·군·구까지는 남긴다. 그것만으로는 어디 사는지 알 수 없고, "제주시도 배송돼요?" 같은 이야기에 필요하다.
    private static final Pattern ADDRESS =
            Pattern.compile(
                    // 번지가 가까이에 없으면 바로 그만둔다. 길게 이어 쓴 글이 채팅을 붙잡지 않게 한다.
                    "(?=[^0-9]{4,40}[0-9])"
                            + REGION
                            + "[\\s,]*(?<hide>(?:"
                            + TOWN
                            + "|"
                            + ROAD
                            + ")\\s*(?:산\\s*|지하\\s*)?"
                            + NUMBER
                            + END
                            + "(?:[,/]?\\s*(?:"
                            + UNIT
                            + "|[0-9]{1,4}(?:호|층)))?)");

    // 시·도 없이 "테헤란로 123 101동 1203호"나 "101동 1203호"만 쓴 것. "5동 3호"처럼 짧으면 색이나 크기 번호일 수 있어 그대로 둔다.
    private static final Pattern APARTMENT =
            Pattern.compile(
                    "(?<hide>(?:"
                            + ROAD
                            + "\\s*"
                            + NUMBER
                            + ",?\\s+)?(?<![0-9A-Za-z])(?=[0-9]{3,4}동|[0-9A-Za-z]{1,4}동\\s*[0-9]{3})"
                            + UNIT
                            + ")");

    private static final List<Pattern> SURE = List.of(MOBILE, LANDLINE, ADDRESS, APARTMENT);
    private static final Pattern LETTER = Pattern.compile("[0-9A-Za-z가-힣]");

    private PersonalInfo() {}

    /** 글자 수는 그대로다. 저장할 수 있는 길이를 넘지 않는다. */
    public static String mask(String text) {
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
