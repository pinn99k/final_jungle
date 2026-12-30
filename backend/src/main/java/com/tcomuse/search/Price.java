package com.tcomuse.search;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 문장에 적힌 가격의 범위. 적지 않은 쪽은 {@code null}이다. */
record Price(Integer min, Integer max) {

    static final Price ANY = new Price(null, null);

    private static final String KOREAN = "일이삼사오육칠팔구";
    private static final int LARGEST = 1_000_000_000;

    /** "5만 원피스"와 "3만 원목 의자"의 '원'은 돈이 아니다. "3만원목도리"처럼 붙여 쓴 것은 돈으로 본다. */
    private static final String WON =
            "\\s*원(?!피스)(?<!\\s원(?=두(?!꺼|툼)|목(?!도리|걸이|폴라)|형(?!광)|단(?!화|발)|터치|룸|숭이))";

    /** "10만원 대형 가방", "3만원 밑반찬"은 가격의 범위를 말한 것이 아니다. */
    private static final String IN_THE_RANGE_OF =
            "(?:(?<!\\s)대(?!형|용량|게|야|걸레|자리|접(?!시))|(?<=\\s)대(?=\\s|$|로|의))";

    static final String LIMIT =
            "이하|아래|미만|초과|까지|밑(?!반찬|창|단)|안쪽|이내|안에서|이상|부터|에서"
                    + "|(?:[도이은을를]\\s*)?(?:안\\s*(?:넘(?:어가)?(?:는|게|고|으?면|었으면)?|[되돼](?:는|게|고|면))"
                    + "|넘(?:어가)?지[는도]?\\s*(?:않(?:는|게|고|으면|았으면)?|말고|마)"
                    + "|넘(?!버)(?:어가)?(?:는|게|고|으?면)?)";

    /** 수와 아니라는 말 사이에 끼는 말. "3만원 이하 은 말고"의 띄어 쓴 "은"은 조사가 아니다. "넘는 거 다 빼고"의 "다"도 든다. */
    static final String LINK = "(?:인|이면|면|짜리|으?로)?(?:\\s*[거것건걸게])?[은는도이가]?\\s*(?:(?:다|모두|전부)\\s*)?";

    /** "10만원 이상은 안 되는"은 10만원보다 싼 것이고, "10만원 이하 아니면 싫어"는 10만원 이하를 찾는 말이다. {@link #isNot}으로 읽는다. */
    static final String NOT =
            "(?:LINK(?<unless>UNLESS)(?=LINK(?:NEGATION)))?(?:LINK(?<not>NEGATION))?"
                    .replace("LINK", LINK)
                    .replace("UNLESS", anyOf(SentenceParser.UNLESS))
                    .replace("NEGATION", anyOf(SentenceParser.NEGATIONS));

    /** "10만원 넘으면 비싸요", "10만원 이상은 부담돼요"는 그보다 싼 것을 찾는 말이다. "부담 없는"과 "부담스럽지 않은"은 아니다. */
    private static final String TOO_MUCH =
            "(?:" + LINK + "(?<much>(?:비싸|비쌈|부담)(?!\\s*[이은도]?\\s*(?:없|안)|[가-힣]*지\\s*않)[가-힣]*))?";

    /** 숫자 뒤에 '만'이나 '원'이 있어야 가격이다. "2인용", "15인치"는 가격이 아니다. */
    private static final Pattern AMOUNT =
            Pattern.compile(
                    "(?:(?<man>[0-9]{1,5}(?:\\.[0-9])?|[일이삼사오육칠팔구십백]{0,5})\\s*만\\s*"
                            + "(?:(?<cheon>[0-9]|[일이삼사오육칠팔구]?)\\s*천)?(?<won>"
                            + WON
                            + ")?"
                            + "|(?<onlyCheon>[0-9]{1,3}|[일이삼사오육칠팔구])\\s*천"
                            + WON
                            + "|(?<digits>[0-9]{3,9})"
                            + WON
                            + ")"
                            + "\\s*(?<range>"
                            + IN_THE_RANGE_OF
                            + "|"
                            + LIMIT
                            + ")?"
                            + NOT
                            + TOO_MUCH);

    /** 물결표로 이은 두 수. "K200-50000원"의 모델 이름과 전화번호의 가운데는 앞의 수로 보지 않는다. */
    private static final Pattern RANGE =
            Pattern.compile(
                    "(?<![A-Za-z0-9,.-])(?<from>[0-9][0-9,]*(?:\\.[0-9])?)\\s*(?<cheon>천)?\\s*[~～-]\\s*"
                            + "(?=(?<to>[0-9][0-9,]*(?:\\.[0-9])?)(?:\\s*(?<unit>만|천(?="
                            + WON
                            + "))|"
                            + WON
                            + "))");

    /** "5~10만원", "5,000~10,000원", "5천~1만원"의 앞에도 단위를 붙인다. */
    static String spellOutRange(String text) {
        return RANGE.matcher(text)
                .replaceAll(found -> {
                    String from = found.group("from");
                    String unit = found.group("unit");
                    if (found.group("cheon") != null) {
                        return from + "천원 ";
                    }
                    // "5000~1만원"의 5000은 5,000만 원이 아니라 5,000원이다.
                    if (unit != null && plain(from) < plain(found.group("to"))) {
                        return from + (unit.equals("천") ? "천원 " : "만 ");
                    }
                    return plain(from) >= 100 ? from + "원 " : found.group();
                });
    }

    private static double plain(String number) {
        return Double.parseDouble(number.replace(",", ""));
    }

    private static final Pattern WANT = Pattern.compile("해|하|함|합|했|할|한");

    /**
     * @param not 빼 달라고 한 가격대. 없으면 {@link #ANY}다
     */
    record Found(Price price, Price not, String rest) {}

    /** 가격을 떼어 낸다. 뗀 자리는 띄어쓰기로 남겨 앞뒤의 말이 붙지 않게 한다. */
    static Found takeFrom(String text) {
        Integer[] range = new Integer[2];
        // 바로 앞에 '이하', '이상' 없이 적은 가격. "5만원~10만원"의 아래쪽이 된다.
        Integer[] bare = new Integer[1];
        // 바로 앞의 "5만원"이나 "5만원에서"와 그 끝자리. "5만원에서 10만원 말고"는 그 사이를 빼 달라는 말이다.
        int[] from = new int[2];
        Price[] unwanted = {ANY};
        String rest =
                AMOUNT.matcher(text)
                        .replaceAll(found -> {
                            // "만두", "십만"처럼 숫자도 '원'도 없으면 가격으로 보지 않는다.
                            if (!isPrice(found, text)) {
                                return found.group();
                            }
                            int won = amount(found);
                            String limit = found.group("range");
                            boolean around = limit == null || limit.strip().equals("대");
                            if (around && isNot(found)) {
                                unwanted[0] = around(won, limit != null);
                                if (from[0] > 0
                                        && from[0] < won
                                        && text.substring(from[1], found.start()).isBlank()) {
                                    int most = limit == null ? won : unwanted[0].max;
                                    unwanted[0] = new Price(from[0], most);
                                    range[0] = range[1] = null;
                                }
                                bare[0] = null;
                                return " ";
                            }
                            if (found.group("much") != null) {
                                range[1] = limit != null && limit.contains("넘") ? won : won - 1;
                                return " ";
                            }
                            narrow(range, won, limit, isNot(found));
                            if (bare[0] != null
                                    && bare[0] < won
                                    && range[1] != null
                                    && range[1] >= won - 1) {
                                range[0] = bare[0];
                            }
                            bare[0] = limit == null ? won : null;
                            from[0] = limit == null || limit.equals("에서") ? won : 0;
                            from[1] = found.end();
                            return " ";
                        });
        return new Found(new Price(range[0], range[1]), unwanted[0], rest);
    }

    /** {@link #NOT}에 걸린 말이 아니라는 뜻인지. 아니라는 말이 둘이면 원한다는 말이다. */
    static boolean isNot(MatchResult found) {
        return found.group("not") != null && found.group("unless") == null;
    }

    /** 긴 말부터 견주게 늘어놓는다. 한 글자로 끝나는 말은 낱말이 거기서 끝날 때만 믿는다. */
    static String anyOf(Set<String> words) {
        return words.stream()
                .sorted(Comparator.comparing(String::length).reversed())
                .map(word ->
                        word.replace("_", "\\s*")
                                + (word.length() - word.indexOf('_') == 2 ? "(?![가-힣])" : ""))
                .collect(Collectors.joining("|"));
    }

    private static boolean isPrice(MatchResult found, String text) {
        String man = found.group("man");
        if (man != null && man.isEmpty() && found.group("won") != null) {
            // "가방만 원해요"의 '만'은 앞말에 붙은 조사다. "만원하는 양말"은 가격이다.
            boolean attached =
                    found.start() > 0 && Character.isLetter(text.charAt(found.start() - 1));
            return !attached || !WANT.matcher(text.substring(found.end("won"))).lookingAt();
        }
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

    private static void narrow(Integer[] range, int won, String words, boolean not) {
        String kind = words == null ? "" : words.replaceAll("\\s", "");
        if (!kind.isEmpty() && !kind.equals("대")) {
            Limit limit = Limit.read(kind, not);
            int nearest = limit.itself() ? won : limit.above() ? won + 1 : won - 1;
            range[limit.above() ? 0 : 1] = nearest;
        } else if (kind.isEmpty() && range[0] != null) {
            range[1] = won;
        } else {
            Price around = around(won, kind.equals("대"));
            range[0] = around.min;
            range[1] = around.max;
        }
    }

    /** 5만 원대는 5만~5만 9,999원, 10만 원대는 10만~19만 9,999원이다. "5만 원 가방"은 5만 원 근처를 찾는 말로 본다. */
    private static Price around(int won, boolean band) {
        if (band) {
            int width = won >= 100_000 && won % 100_000 == 0 ? 100_000 : 10_000;
            return new Price(won, won + width - 1);
        }
        return new Price((int) (won * 0.8), (int) Math.min(won * 1.2, LARGEST));
    }

    /**
     * 적은 수에서 어느 쪽을 찾는지.
     *
     * @param above 위쪽인지. 아니면 아래쪽이다
     * @param itself 적은 수도 드는지. "10만원 이하"에는 10만원이 들고 "10만원 미만"과 "10만원 아래"에는 들지 않는다
     */
    record Limit(boolean above, boolean itself) {

        /**
         * @param written {@link #LIMIT}에 걸린 말
         * @param not {@link #NOT}이 뒤에 붙었는지. "10만원 이상 말고"는 10만원 미만이다
         */
        static Limit read(String written, boolean not) {
            String word = written.replaceAll("\\s", "");
            boolean over =
                    word.equals("초과")
                            || (word.contains("넘") && !word.contains("안넘") && !word.contains("지"));
            boolean under =
                    List.of("미만", "아래", "밑").contains(word)
                            || word.contains("안되")
                            || word.contains("안돼");
            boolean above = over || word.equals("이상") || word.equals("부터") || word.equals("에서");
            boolean itself = !over && !under;
            return new Limit(above != not, itself != not);
        }
    }
}
