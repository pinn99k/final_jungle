package com.tcomuse.search;

import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** 문장에 적힌 가격의 범위. 적지 않은 쪽은 {@code null}이다. */
record Price(Integer min, Integer max) {

    static final Price ANY = new Price(null, null);

    private static final String KOREAN = "일이삼사오육칠팔구";
    private static final int LARGEST = 1_000_000_000;

    /** 숫자 뒤에 '만'이나 '원'이 있어야 가격이다. "2인용", "15인치"는 가격이 아니다. */
    private static final Pattern AMOUNT =
            Pattern.compile(
                    "(?:(?<man>[0-9]{1,5}(?:\\.[0-9])?|[일이삼사오육칠팔구십백]{0,5})\\s*만\\s*"
                            + "(?:(?<cheon>[0-9]|[일이삼사오육칠팔구]?)\\s*천)?\\s*(?<won>원)?"
                            + "|(?<onlyCheon>[0-9]{1,3}|[일이삼사오육칠팔구])\\s*천\\s*원"
                            + "|(?<digits>[0-9]{3,9})\\s*원)"
                            + "\\s*(?<range>대|이하|아래|미만|까지|밑|안쪽|이내|안에서|안\\s*넘(?:는|게|고)?"
                            + "|넘지\\s*않(?:는|게|고)?|이상|넘(?:는|게|고)?|부터|에서)?");

    record Found(Price price, String rest) {}

    /** 가격을 떼어 낸다. 뗀 자리는 띄어쓰기로 남겨 앞뒤의 말이 붙지 않게 한다. */
    static Found takeFrom(String text) {
        Integer[] range = new Integer[2];
        String rest =
                AMOUNT.matcher(text)
                        .replaceAll(found -> {
                            // "만두", "십만"처럼 숫자도 '원'도 없으면 가격으로 보지 않는다.
                            if (!isPrice(found)) {
                                return found.group();
                            }
                            narrow(range, amount(found), found.group("range"));
                            return " ";
                        });
        return new Found(new Price(range[0], range[1]), rest);
    }

    private static boolean isPrice(MatchResult found) {
        String man = found.group("man");
        return man == null
                || found.group("won") != null
                || (!man.isEmpty() && Character.isDigit(man.charAt(0)));
    }

    private static int amount(MatchResult found) {
        double won;
        if (found.group("man") != null) {
            won = number(found.group("man")) * 10_000;
            if (found.group("cheon") != null) {
                won += number(found.group("cheon")) * 1_000;
            }
        } else if (found.group("onlyCheon") != null) {
            won = number(found.group("onlyCheon")) * 1_000;
        } else {
            won = Long.parseLong(found.group("digits"));
        }
        return (int) Math.min(won, LARGEST);
    }

    // "만 원"의 앞처럼 비어 있으면 1이다.
    private static double number(String text) {
        if (text.isEmpty()) {
            return 1;
        }
        if (Character.isDigit(text.charAt(0))) {
            return Double.parseDouble(text);
        }
        int total = 0;
        int digit = 0;
        for (char each : text.toCharArray()) {
            if (each == '십' || each == '백') {
                total += Math.max(digit, 1) * (each == '십' ? 10 : 100);
                digit = 0;
            } else {
                digit = KOREAN.indexOf(each) + 1;
            }
        }
        return total + digit;
    }

    private static void narrow(Integer[] range, int won, String words) {
        String kind = words == null ? "" : words.replaceAll("\\s", "");
        if (kind.equals("대")) {
            // 5만 원대는 5만~5만 9,999원, 10만 원대는 10만~19만 9,999원이다.
            int width = won >= 100_000 && won % 100_000 == 0 ? 100_000 : 10_000;
            range[0] = won;
            range[1] = won + width - 1;
        } else if (kind.equals("이상")
                || kind.equals("부터")
                || kind.equals("에서")
                || (kind.startsWith("넘") && !kind.startsWith("넘지"))) {
            range[0] = won;
        } else if (!kind.isEmpty() || range[0] != null) {
            range[1] = won;
        } else {
            // "5만 원 가방"은 5만 원 근처를 찾는 말로 본다.
            range[0] = (int) (won * 0.8);
            range[1] = (int) Math.min(won * 1.2, LARGEST);
        }
    }
}
