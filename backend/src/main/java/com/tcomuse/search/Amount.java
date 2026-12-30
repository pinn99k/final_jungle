package com.tcomuse.search;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 문장에 적힌 무게나 부피. 적지 않은 쪽은 {@code null}이고, "500g"처럼 하나만 적으면 양쪽이 같다.
 *
 * @param unit 무게는 g, 부피는 ml로 맞춘다. 상품 정보에도 이 단위의 값이 함께 저장되어 있다
 */
record Amount(String unit, Edge min, Edge max) {

    /**
     * 범위의 끝.
     *
     * @param itself 이 값도 드는지. "1kg 이하"에는 1kg이 들고 "1kg 미만"에는 들지 않는다
     */
    record Edge(BigDecimal value, boolean itself) {}

    private static final Map<String, String> UNITS =
            Map.ofEntries(
                    Map.entry("g", "g"),
                    Map.entry("그램", "g"),
                    Map.entry("kg", "kg"),
                    Map.entry("킬로그램", "kg"),
                    Map.entry("킬로", "kg"),
                    Map.entry("키로", "kg"),
                    Map.entry("ml", "ml"),
                    Map.entry("밀리리터", "ml"),
                    Map.entry("l", "l"),
                    Map.entry("리터", "l"));

    /** 앞의 단위 하나가 뒤의 단위 천 개다. */
    private static final Map<String, String> THOUSANDS = Map.of("kg", "g", "l", "ml");

    // "k200g"의 200과 "2xl"의 l, "5g 스마트폰"의 5g는 무게나 부피가 아니다.
    private static final Pattern WRITTEN =
            Pattern.compile(
                    "(?<![a-z0-9.])(?![345]g(?!\\s*(?:"
                            + Price.LIMIT
                            + ")|[a-z]))(?<number>[0-9]{1,6}(?:\\.[0-9]{1,3})?)\\s*"
                            + "(?<unit>킬로그램|밀리리터|킬로|키로|그램|리터|kg|ml|g|l)(?![a-z0-9]|바이트)"
                            + "\\s*(?:(?<range>"
                            + Price.LIMIT
                            + ")"
                            + Price.NOT
                            + ")?");

    /** "500g 말고 1kg 원두"의 500g은 찾는 것이 아니다. 모르는 말로 남겨 비슷한 것으로 준다. */
    private static final Pattern NOT_THIS =
            Pattern.compile(Price.LINK + "(?:" + Price.anyOf(SentenceParser.NEGATIONS) + ")");

    /**
     * @param amount 적지 않았으면 {@code null}이다
     */
    record Found(Amount amount, String rest) {}

    /** 무게나 부피를 떼어 낸다. 둘 다 적었으면 먼저 적은 단위만 본다. */
    static Found takeFrom(String text) {
        Matcher written = WRITTEN.matcher(text);
        Amount amount = null;
        StringBuilder rest = new StringBuilder();
        while (written.find()) {
            if (written.group("range") == null
                    && NOT_THIS.matcher(text.substring(written.end())).lookingAt()) {
                continue;
            }
            Amount next = read(written);
            if (amount != null && !amount.unit.equals(next.unit)) {
                continue;
            }
            amount = amount == null ? next : amount.and(next);
            written.appendReplacement(rest, " ");
        }
        return new Found(amount, written.appendTail(rest).toString());
    }

    private static Amount read(MatchResult written) {
        String unit = UNITS.get(written.group("unit"));
        BigDecimal number = new BigDecimal(written.group("number"));
        String smaller = THOUSANDS.get(unit);
        BigDecimal value = smaller == null ? number : number.movePointRight(3);
        if (smaller != null) {
            unit = smaller;
        }
        String limit = written.group("range");
        if (limit == null) {
            Edge exactly = new Edge(value, true);
            return new Amount(unit, exactly, exactly);
        }
        Price.Limit found = Price.Limit.read(limit, Price.isNot(written));
        Edge edge = new Edge(value, found.itself());
        return found.above() ? new Amount(unit, edge, null) : new Amount(unit, null, edge);
    }

    /** "500g~1kg"와 "500g 이상 1kg 이하"는 사이를 찾는 말이다. */
    private Amount and(Amount next) {
        return new Amount(unit, min == null ? next.min : min, next.max == null ? max : next.max);
    }

    @JsonIgnore
    boolean isExact() {
        return min != null && min.equals(max);
    }

    /** 상품 이름에 이 양을 적는 여러 모양. 상품 정보에 적지 않은 상품은 이름으로 찾는다. */
    List<String> asWords() {
        String bigger = unit.equals("g") ? "kg" : "l";
        return Stream.of(plain(min.value) + unit, plain(min.value.movePointLeft(3)) + bigger)
                .toList();
    }

    private static String plain(BigDecimal number) {
        return number.stripTrailingZeros().toPlainString();
    }
}
