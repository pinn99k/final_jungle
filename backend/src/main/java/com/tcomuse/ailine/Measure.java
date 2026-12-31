package com.tcomuse.ailine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 글에 적힌 수 하나. "사만 오천 원"과 "45,000원", "1.2kg"과 "1,200그램"은 같은 값이다.
 *
 * @param unit 잰 것의 종류. 단위가 없으면 {@code null}이다
 * @param value 종류마다 정한 가장 작은 단위로 바꾼 값
 * @param written 적힌 수. 단위를 바꾸기 전이다
 * @param of 바로 앞의 말. "세로 88cm"의 '세로'다. 없으면 비어 있다
 */
record Measure(Unit unit, BigDecimal value, BigDecimal written, String of, int start, int end) {

    /** {@code counts}는 세는 말이다. "두 벌 사시면"처럼 상품의 사실이 아닐 때가 많아 느슨하게 본다. */
    enum Unit {
        WON(false),
        PERCENT(false),
        /** "1+1" */
        BONUS(false),
        LENGTH(false),
        /** "밀리". 밀리미터일 수도 밀리리터일 수도 있다. */
        MILLI(false),
        INCH(false),
        AREA(false),
        WEIGHT(false),
        VOLUME(false),
        DAYS(false),
        MONTHS(false),
        YEAR(false),
        MONTH(false),
        /** "1월 8일" */
        DATE(false),
        MINUTES(false),
        /** "낮 12시" */
        CLOCK(false),
        TEMPERATURE(false),
        POWER(false),
        VOLTAGE(false),
        FREQUENCY(false),
        SOUND(false),
        BATTERY(false),
        CALORIE(false),
        SWEETNESS(false),
        GRADE(false),
        SCORE(false),
        PIECE(true),
        SHEET(true),
        PAIR(true),
        CLOTHES(true),
        PACK(true),
        BOX(true),
        SET(true),
        SERVING(true),
        PERSON(false),
        LAYER(false),
        STEP(true),
        KIND(true),
        PAGE(true),
        BOTTLE(true),
        ANIMAL(true),
        CHANNEL(true),
        ROOM(true);

        final boolean counts;

        Unit(boolean counts) {
            this.counts = counts;
        }
    }

    /**
     * @param names 단위를 적는 말. 바로 뒤를 보고 가리는 것도 있다
     */
    private record Scale(Unit unit, BigDecimal times, String names, Pattern pattern) {}

    // "200분이 오셨어요"의 분은 사람이다.
    private static final String PEOPLE =
            "[이은을도]?\\s*(?:넘게\\s*)?(?:오[셨시신]|들어[오와]|계[시신셔]|접속|모[이여]|참여|보고)";

    // "화이트 열네 대, 민트 다섯 대 남았어요"의 대. "30대 여성"은 아니다.
    private static final String LEFT =
            "[,.!]|가\\s|\\s*(?:남|있|한정|뿐|만\\s|씩|해서|합쳐|준비|예요|이에요|입니다|정도|팔|$)";
    private static final List<Scale> SCALES =
            List.of(
                    scale(Unit.WON, "1", "원"),
                    scale(Unit.PERCENT, "1", "%|％|퍼센트|프로(?![가-힣]{2})"),
                    scale(Unit.LENGTH, "10", "센티미터|센치|센티|cm|㎝"),
                    scale(Unit.LENGTH, "1", "밀리미터|mm|㎜"),
                    scale(Unit.MILLI, "1", "밀리(?!리터|그램|미터|암페어)"),
                    scale(Unit.LENGTH, "1000", "미터|m(?![a-z0-9²㎡])"),
                    scale(Unit.INCH, "1", "인치|inch|형(?=[\\s,.]|$)"),
                    scale(Unit.AREA, "1", "㎡|m²|m2|제곱미터|평방미터"),
                    scale(Unit.AREA, "3.3058", "평(?=\\s|[,.!?]|이|은|에|까지|정도|대|짜리|$)"),
                    scale(Unit.WEIGHT, "1000", "킬로그램|킬로(?!칼|와트|미터)|키로|kg|㎏"),
                    scale(Unit.WEIGHT, "0.001", "밀리그램|mg"),
                    scale(Unit.WEIGHT, "1", "그램|g(?![a-z0-9])"),
                    scale(Unit.VOLUME, "1", "밀리리터|ml|㎖"),
                    scale(Unit.VOLUME, "1000", "리터|l(?![a-z0-9])"),
                    scale(Unit.DAYS, "1", "일(?=\\s|[,.!?~]|간|동안|안|이|에|만|부터|까지|정도|쯤|내|뒤|후|이내|$)"),
                    scale(Unit.DAYS, "7", "주일|주(?=\\s|[,.!?]|간|동안|안|만|이|면|에|마다|정도|쯤|$)"),
                    scale(Unit.MONTHS, "1", "개월|달(?![러콤걀])"),
                    scale(Unit.MONTHS, "12", "년"),
                    scale(Unit.MONTH, "1", "월"),
                    scale(Unit.MINUTES, "60", "시간"),
                    scale(Unit.MINUTES, "1", "분(?![의류할위홍리야명들께한]|" + PEOPLE + ")"),
                    scale(Unit.MINUTES, "0.0166666667", "초"),
                    scale(Unit.CLOCK, "1", "시(?=\\s|에|까지|부터|이전|[,.!?]|$)"),
                    scale(
                            Unit.TEMPERATURE,
                            "1",
                            "℃|°c|도(?=\\s|[,.!?]|에|의|이|로|까지|씨|정도|만|예|면|를|$)(?!\\s*(?:있|없|나와|나오|준비|가능|품절|남))"),
                    scale(Unit.POWER, "1", "와트|w(?![a-z])"),
                    scale(Unit.POWER, "1000", "킬로와트(?!\\s?시)|kw(?!h)"),
                    scale(Unit.VOLTAGE, "1", "볼트|v(?![a-z])"),
                    scale(Unit.FREQUENCY, "1", "헤르츠|hz"),
                    scale(Unit.SOUND, "1", "데시벨|db"),
                    scale(Unit.BATTERY, "1", "mah|밀리암페어"),
                    scale(Unit.CALORIE, "1", "킬로칼로리|칼로리|kcal"),
                    scale(Unit.SWEETNESS, "1", "브릭스|brix"),
                    scale(Unit.GRADE, "1", "등급"),
                    scale(Unit.SCORE, "1", "점(?=\\s|[,.!?]|이|을|으로|대|$)"),
                    scale(Unit.PIECE, "1", "개(?!월|봉|국|선)|알(?!레|갱)|대(?=" + LEFT + ")"),
                    scale(Unit.SHEET, "1", "장(?![가-힣]*(?:점|갑))|매(?!트|장|운|진)"),
                    scale(Unit.PAIR, "1", "켤레|쌍(?!둥)"),
                    scale(Unit.CLOTHES, "1", "벌"),
                    scale(Unit.PACK, "1", "봉지|봉|팩|포(?!인|함|장|켓)"),
                    scale(Unit.BOX, "1", "박스|상자"),
                    scale(Unit.SET, "1", "세트|묶음"),
                    scale(Unit.SERVING, "1", "인분"),
                    scale(Unit.PERSON, "1", "인용|명|분(?=" + PEOPLE + ")"),
                    scale(Unit.LAYER, "1", "겹(?!살)|중(?=\\s*(?:바닥|구조|코팅|진공|단열))"),
                    scale(Unit.STEP, "1", "단계"),
                    scale(
                            Unit.KIND,
                            "1",
                            "가지|종류|색(?=[은이도,]|\\s*(?:다|모두|전부|중)\\s|으로)|종(?=\\s|[,.!?]|이|으로|$)"),
                    scale(Unit.PAGE, "1", "쪽|페이지"),
                    scale(Unit.BOTTLE, "1", "병|캔"),
                    scale(Unit.ANIMAL, "1", "마리"),
                    scale(Unit.CHANNEL, "1", "채널"),
                    scale(Unit.ROOM, "1", "칸"));

    private static final Map<String, Integer> NATIVE =
            Map.ofEntries(
                    Map.entry("한", 1),
                    Map.entry("두", 2),
                    Map.entry("세", 3),
                    Map.entry("석", 3),
                    Map.entry("네", 4),
                    Map.entry("넉", 4),
                    Map.entry("다섯", 5),
                    Map.entry("여섯", 6),
                    Map.entry("일곱", 7),
                    Map.entry("여덟", 8),
                    Map.entry("아홉", 9),
                    Map.entry("열", 10),
                    Map.entry("스무", 20),
                    Map.entry("스물", 20),
                    Map.entry("서른", 30),
                    Map.entry("마흔", 40),
                    Map.entry("쉰", 50),
                    Map.entry("예순", 60),
                    Map.entry("일흔", 70),
                    Map.entry("여든", 80),
                    Map.entry("아흔", 90));

    /** 세는 말 없이 혼자 쓰는 수. "안에 둘, 밖에 넷" */
    private static final Map<String, Integer> ALONE = Map.of("하나", 1, "둘", 2, "셋", 3, "넷", 4);

    /** 단위까지 한 낱말인 것. */
    private static final Map<String, Measure> WHOLE =
            Map.ofEntries(
                    Map.entry("1+1", whole(Unit.BONUS, 1)),
                    Map.entry("원플러스원", whole(Unit.BONUS, 1)),
                    Map.entry("2+1", whole(Unit.BONUS, 2)),
                    Map.entry("투플러스원", whole(Unit.BONUS, 2)),
                    Map.entry("일주일", whole(Unit.DAYS, 7)),
                    Map.entry("이틀", whole(Unit.DAYS, 2)),
                    Map.entry("사흘", whole(Unit.DAYS, 3)),
                    Map.entry("나흘", whole(Unit.DAYS, 4)),
                    Map.entry("닷새", whole(Unit.DAYS, 5)),
                    Map.entry("열흘", whole(Unit.DAYS, 10)),
                    Map.entry("보름", whole(Unit.DAYS, 15)),
                    Map.entry("반년", whole(Unit.MONTHS, 6)),
                    Map.entry("반값", whole(Unit.PERCENT, 50)));

    private static final String DIGITS = "[0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?";
    private static final String SINO = "[영공일이삼사오육칠팔구십백천만억]";
    // 앞말의 조사와 헷갈리지 않게, 한글로 적은 수는 띄어쓰기 바로 뒤에서만 시작한다. "가격이 만 원"의 '이'와 "L이 M보다"의 '이'는 수가 아니다.
    private static final String NUMBER =
            "(?<number>(?:(?<![0-9.])%1$s\\s?[십백천만억]*|(?<![가-힣a-zA-Z])%2$s+(?![곱흔])(?:\\s?점\\s?%2$s+)?)(?:(?<=[천만억])\\s?(?:%1$s\\s?[십백천만억]*|%2$s+))*)"
                    .formatted(DIGITS, SINO);
    private static final String COUNTED =
            "(?<![가-힣])(?<native>(?:열|스물|서른|마흔|쉰|예순|일흔|여든|아흔)\\s?(?:한|두|세|네|다섯|여섯|일곱|여덟|아홉)|"
                    + "한|두|세|석|네|넉|다섯|여섯|일곱|여덟|아홉|열|스무|서른|마흔|쉰|예순|일흔|여든|아흔)";
    private static final String UNITS = String.join("|", longestFirst());

    private static final Pattern WRITTEN =
            Pattern.compile(
                    "(?<![가-힣])(?<whole>(?<![0-9.])[12]\\s?\\+\\s?1(?![0-9])|[원투]\\s?플러스\\s?원|일주일|이틀|사흘|나흘|닷새|열흘|보름(?!달)|반년|반값)"
                            + "|"
                            + NUMBER
                            + "\\s*(?<unit>"
                            + UNITS
                            + ")?|"
                            + COUNTED
                            + "\\s*(?<counter>대(?="
                            + LEFT
                            + ")|시간|달(?![러콤걀])|주(?=\\s|동안|간|에|마다)|"
                            + "가지|종류|개(?!월|봉|국|선)|알|장|매|벌|켤레|겹|봉지|봉|팩|병|캔|마리|세트|묶음|명|칸|박스|상자|단계|쌍(?!둥)|평(?=\\s|이|은|에|까지|정도|짜리)|시(?=\\s|에|까지|부터|이전)|색(?=[은이도,]|\\s*(?:다|모두|전부|중)\\s|으로))"
                            + "|(?<![가-힣])(?<alone>둘|셋|넷|다섯|여섯|일곱|여덟|아홉|열)(?=\\s*,|\\s+(?:해서|합쳐|합해)|\\s*[.!]?$)");

    // 원으로 시작하는 다른 말
    private static final Pattern NOT_WON =
            Pattern.compile("원(?=하|했|한\\s|래|피스|단|목|형|터치|룸|두|산지|료|인(?!데|\\s|지|가)|조|플러스|\\+)");
    private static final List<Unit> ADDED =
            List.of(Unit.WEIGHT, Unit.VOLUME, Unit.LENGTH, Unit.MINUTES, Unit.MONTHS);
    private static final Pattern HALF =
            Pattern.compile("\\s?반(?=이[에라고나며]|예|입|\\s|[,.!?]|$|쯤|정도|짜리|을|은)");
    private static final Pattern COPULA = Pattern.compile("고|에요|며|라|죠|지|니|거|네|랍|었");
    private static final Pattern TENS = Pattern.compile("[이삼사오육칠팔구]십");
    private static final Pattern ONE_LETTER = Pattern.compile("[영공일이삼사오육칠팔구]");
    // 한 글자 수에 이 단위가 붙으면 다른 말일 때가 많다. "이 주", "이 일", "오 분"
    private static final Pattern AMBIGUOUS_UNIT =
            Pattern.compile("일|주|주일|분|초|도|장|매|개|알|명|종|봉|포|벌|병|캔|칸|월|중|형|팩");
    private static final Pattern NOT_NAME =
            Pattern.compile("(?:약|총|딱|무려|단돈|겨우|각각|최대|최소|대략|거의|정확히|단|무게가|함량)$");
    private static final Pattern JOSA =
            Pattern.compile("(?<=.)(?:까지|부터|이랑|하고|에는|에도|으로|은|는|이|가|도|만|의|을|를|에|랑|과|와)$");
    private static final Pattern COUNTED_BEFORE =
            Pattern.compile(
                    "(?<![가-힣0-9])(?:한|두|세|네|1|2|3|4)\\s*(?:봉지|봉|팩|개|알|장|매|병|캔|박스|상자|세트|묶음|벌|켤레)(?:에|당|에는|에만)?\\s*$");
    private static final Pattern BEFORE = Pattern.compile("([가-힣A-Za-z]+)[\\s:(（=]*$");
    // "200 × 세로 88 × 높이 82cm"와 "20~25알"의 앞 수는 뒤의 단위를 쓴다.
    private static final Pattern SHARED_UNIT =
            Pattern.compile("\\s*(?:[×x*~～–-]|에서)\\s*(?:[가-힣]{1,4}\\s*)?");

    /** 글에 적힌 수를 앞에서부터. */
    static List<Measure> read(String written) {
        String text = written.toLowerCase();
        List<Measure> found = new ArrayList<>();
        Matcher matcher = WRITTEN.matcher(text);
        while (matcher.find()) {
            Measure measure = read(matcher, text);
            Measure before = found.isEmpty() ? null : found.getLast();
            // "9월 1일"의 1일은 하루 동안이 아니라 날짜다.
            if (measure != null
                    && measure.unit == Unit.DAYS
                    && before != null
                    && before.unit == Unit.MONTH
                    && text.substring(before.end, measure.start).isBlank()) {
                BigDecimal date = before.written.movePointRight(2).add(measure.written);
                found.add(new Measure(Unit.DATE, date, date, "", measure.start, measure.end));
                continue;
            }
            if (measure == null) {
                continue;
            }
            if (HALF.matcher(text.substring(measure.end)).lookingAt()
                    && ADDED.contains(measure.unit)) {
                measure = measure.andHalf(text);
            }
            if (before != null && measure.isCentimeters(before, text)) {
                found.set(found.size() - 1, before.plus(of(Unit.LENGTH, measure)));
            } else if (before != null && measure.continues(before, text)) {
                found.set(found.size() - 1, before.plus(measure));
            } else {
                found.add(measure);
            }
        }
        for (int i = found.size() - 2; i >= 0; i--) {
            Measure one = found.get(i);
            Measure next = found.get(i + 1);
            if (one.unit == null
                    && next.unit != null
                    && SHARED_UNIT.matcher(text.substring(one.end, next.start)).matches()) {
                BigDecimal times = next.value.signum() == 0 ? BigDecimal.ONE : next.times();
                found.set(
                        i,
                        new Measure(
                                next.unit,
                                one.written.multiply(times),
                                one.written,
                                one.of,
                                one.start,
                                one.end));
            }
        }
        return found;
    }

    boolean sameAs(Measure other) {
        return unit != null && other.unit != null
                ? unit == other.unit && value.compareTo(other.value) == 0
                : written.compareTo(other.written) == 0;
    }

    /** "높이"와 "높이가"는 같은 이름이다. 어디까지가 조사인지 몰라서 뗀 것과 떼지 않은 것을 모두 견준다. */
    boolean isNamedLike(Measure other) {
        String mine = JOSA.matcher(of).replaceFirst("");
        String others = JOSA.matcher(other.of).replaceFirst("");
        return !of.isEmpty()
                && !other.of.isEmpty()
                && (of.equals(other.of)
                        || of.equals(others)
                        || mine.equals(other.of)
                        || mine.equals(others));
    }

    /** 단위 없이 적은 수를 옆의 수와 같은 단위로 읽는다. "M이 118, L이 124cm" */
    static Measure of(Unit unit, Measure bare) {
        BigDecimal times =
                SCALES.stream()
                        .filter(each -> each.unit == unit)
                        .map(Scale::times)
                        .findFirst()
                        .orElse(BigDecimal.ONE);
        return new Measure(
                unit, bare.written.multiply(times), bare.written, bare.of, bare.start, bare.end);
    }

    static Measure of(Unit unit, long value) {
        return new Measure(unit, BigDecimal.valueOf(value), BigDecimal.valueOf(value), "", 0, 0);
    }

    Measure as(Unit other) {
        return new Measure(other, value, written, of, start, end);
    }

    private static Measure read(Matcher matcher, String text) {
        String of = nameBefore(text.substring(0, matcher.start()));
        if (matcher.group("whole") != null) {
            Measure whole = WHOLE.get(matcher.group("whole").replaceAll("\\s", ""));
            return new Measure(
                    whole.unit, whole.value, whole.written, of, matcher.start(), matcher.end());
        }
        if (matcher.group("alone") != null) {
            String word = matcher.group("alone");
            BigDecimal number =
                    BigDecimal.valueOf(ALONE.getOrDefault(word, NATIVE.getOrDefault(word, 0)));
            return new Measure(null, number, number, of, matcher.start(), matcher.end());
        }
        if (matcher.group("native") != null) {
            BigDecimal number = BigDecimal.valueOf(readNative(matcher.group("native")));
            Scale scale = scaleOf(matcher.group("counter"), text, matcher.end());
            if (scale == null) {
                return null;
            }
            return new Measure(
                    scale.unit,
                    number.multiply(scale.times),
                    number,
                    of,
                    matcher.start(),
                    matcher.end());
        }
        String digits = matcher.group("number").replaceAll("[\\s,]", "");
        // "나일론 삼십이고"의 '이'는 수가 아니다.
        int end = matcher.end();
        if (matcher.group("unit") == null
                && digits.matches("[^0-9]+이")
                && COPULA.matcher(text.substring(matcher.end("number"))).lookingAt()) {
            digits = digits.substring(0, digits.length() - 1);
            end = matcher.end("number") - 1;
        }
        BigDecimal number = readSino(digits);
        if (number == null) {
            return null;
        }
        String unit = matcher.group("unit");
        boolean spelled = !digits.matches(".*[0-9].*");
        if ("원".equals(unit)
                && NOT_WON.matcher(text.substring(matcher.start("unit"))).lookingAt()) {
            unit = null;
        }
        if (unit == null && spelled && digits.length() < 3 && !TENS.matcher(digits).matches()
                || unit != null
                        && spelled
                        && ONE_LETTER.matcher(digits).matches()
                        && AMBIGUOUS_UNIT.matcher(unit).matches()) {
            return null;
        }
        if (unit == null) {
            return new Measure(
                    null,
                    number,
                    number,
                    of,
                    matcher.start(),
                    Math.min(end, matcher.end("number")));
        }
        Scale scale = scaleOf(unit, text, matcher.end());
        boolean calendar = unit.equals("년") && number.intValue() > 1900;
        return new Measure(
                calendar ? Unit.YEAR : scale.unit,
                calendar ? number : number.multiply(scale.times),
                number,
                of,
                matcher.start(),
                matcher.end());
    }

    /** 수 바로 앞의 말. "약", "딱" 같은 말은 건너뛴다. */
    private static String nameBefore(String text) {
        Matcher word = BEFORE.matcher(text);
        if (!word.find()) {
            return "";
        }
        // "나트륨은 한 봉지에 1,980mg"의 이름은 봉지가 아니라 나트륨이다.
        Matcher counted = COUNTED_BEFORE.matcher(text);
        if (counted.find()) {
            return nameBefore(text.substring(0, counted.start()));
        }
        String name = word.group(1);
        if (NOT_NAME.matcher(name).matches()) {
            return nameBefore(text.substring(0, word.start()));
        }
        return name;
    }

    /** "1킬로 200그램"과 "2시간 30분"은 한 값이다. */
    private boolean continues(Measure before, String text) {
        return unit != null
                && unit == before.unit
                && ADDED.contains(unit)
                && times().compareTo(before.times()) < 0
                && text.substring(before.end, start).isBlank();
    }

    /** "2미터 20"의 20은 센티미터다. */
    private boolean isCentimeters(Measure before, String text) {
        return unit == null
                && before.unit == Unit.LENGTH
                && before.times().compareTo(new BigDecimal("1000")) == 0
                && written.compareTo(BigDecimal.TEN) >= 0
                && written.compareTo(new BigDecimal("100")) < 0
                && text.substring(before.end, start).isBlank();
    }

    /** "3센티 반" */
    private Measure andHalf(String text) {
        BigDecimal half = new BigDecimal("0.5");
        return new Measure(
                unit,
                value.add(times().multiply(half)),
                written.add(half),
                of,
                start,
                text.indexOf('반', end) + 1);
    }

    private Measure plus(Measure next) {
        return new Measure(unit, value.add(next.value), written, of, start, next.end);
    }

    private BigDecimal times() {
        return written.signum() == 0
                ? BigDecimal.ONE
                : value.divide(written, 10, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static int readNative(String number) {
        String joined = number.replace(" ", "");
        Integer one = NATIVE.get(joined);
        if (one != null) {
            return one;
        }
        String tens = joined.startsWith("열") ? "열" : joined.substring(0, 2);
        return NATIVE.get(tens) + NATIVE.get(joined.substring(tens.length()));
    }

    /** "4만5천", "사만오천", "45000", "일점이". 수로 읽을 수 없으면 {@code null}이다. */
    private static BigDecimal readSino(String text) {
        int point = text.indexOf('점');
        if (point > 0) {
            BigDecimal whole = readSino(text.substring(0, point));
            StringBuilder decimals = new StringBuilder("0.");
            for (char each : text.substring(point + 1).toCharArray()) {
                int digit = "영일이삼사오육칠팔구".indexOf(each == '공' ? '영' : each);
                if (digit < 0) {
                    return null;
                }
                decimals.append(digit);
            }
            return whole == null ? null : whole.add(new BigDecimal(decimals.toString()));
        }
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal section = BigDecimal.ZERO;
        BigDecimal digit = null;
        Matcher part = Pattern.compile("[0-9]+(?:\\.[0-9]+)?|.").matcher(text);
        while (part.find()) {
            String each = part.group();
            int place = "십백천".indexOf(each);
            if (place >= 0) {
                section =
                        section.add(
                                (digit == null ? BigDecimal.ONE : digit).movePointRight(place + 1));
                digit = null;
            } else if (each.equals("만") || each.equals("억")) {
                section = section.add(digit == null ? BigDecimal.ZERO : digit);
                BigDecimal many = section.signum() == 0 ? BigDecimal.ONE : section;
                total = total.add(many.movePointRight(each.equals("만") ? 4 : 8));
                section = BigDecimal.ZERO;
                digit = null;
            } else {
                if (digit != null) {
                    return null;
                }
                int one = "영일이삼사오육칠팔구".indexOf(each.equals("공") ? "영" : each);
                digit = one >= 0 ? BigDecimal.valueOf(one) : new BigDecimal(each);
            }
        }
        return total.add(section).add(digit == null ? BigDecimal.ZERO : digit);
    }

    private static Scale scaleOf(String unit, String text, int end) {
        // 단위의 뒤를 보는 모양이 있어 다음 글자까지 붙여 견준다.
        String around = text.substring(end - unit.length());
        return SCALES.stream()
                .filter(each -> {
                    Matcher matcher = each.pattern.matcher(around);
                    return matcher.lookingAt() && matcher.end() == unit.length();
                })
                .findFirst()
                .orElse(null);
    }

    private static List<String> longestFirst() {
        // 길이가 아니라 앞부분이 겹치는 것만 순서를 지키면 된다. "킬로와트"가 "킬로"보다, "개월"이 "개"보다 먼저다.
        return SCALES.stream()
                .flatMap(each -> alternatives(each.names).stream())
                .sorted((a, b) ->
                        Integer.compare(
                                b.replaceAll("\\(.*", "").length(),
                                a.replaceAll("\\(.*", "").length()))
                .toList();
    }

    /** 괄호 밖의 |에서만 나눈다. 대괄호 안에는 괄호를 적지 않는다. */
    private static List<String> alternatives(String pattern) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int from = 0;
        for (int i = 0; i < pattern.length(); i++) {
            char each = pattern.charAt(i);
            depth += each == '(' ? 1 : each == ')' ? -1 : 0;
            if (each == '|' && depth == 0) {
                parts.add(pattern.substring(from, i));
                from = i + 1;
            }
        }
        parts.add(pattern.substring(from));
        return parts;
    }

    private static Scale scale(Unit unit, String times, String names) {
        return new Scale(unit, new BigDecimal(times), names, Pattern.compile(names));
    }

    private static Measure whole(Unit unit, int number) {
        BigDecimal value = BigDecimal.valueOf(number);
        return new Measure(unit, value, value, "", 0, 0);
    }
}
