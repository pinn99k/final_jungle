package com.tcomuse.ailine;

import com.tcomuse.ailine.FactWords.Choice;
import com.tcomuse.ailine.FactWords.Group;
import com.tcomuse.ailine.FactWords.Word;
import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.ailine.Measure.Unit;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductOption;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 한마디를 상품 하나의 정보와 견준다. AI를 부르지 않는다.
 *
 * <p>숫자, 정해진 값(소재, 원산지, 방수, 색, 크기), 재고만 가린다. 그 밖의 사실과 과장은 모르므로 지나간다.
 */
final class FactCheck {

    /**
     * @param reason 막을 것이 없으면 {@code null}이다
     * @param fact 어긋난 정보의 이름
     * @param stated 숫자나 상품 정보를 말했는가. 근거의 이름이 있어야 말할 수 있다
     */
    record Found(Reason reason, String fact, boolean stated) {}

    /** 상품 정보의 칸 하나. */
    private record Field(String name, String key, String text, String choice) {}

    /** 상품 정보에 적힌 수와 그 칸. */
    private record Known(Field field, Measure measure, boolean discount) {}

    private record Blocked(Reason reason, String fact) {}

    private static final Pattern CLAUSE_END =
            Pattern.compile("(?<=[.!?~…]|(?<!필)요|[가-힣]다|죠|(?<!재)고|며|지만|는데|은데|인데|니까|니깐)\\s+");
    // 아니라는 말은 바로 뒤에 있을 때만 그 값의 것이다.
    private static final int NEAR = 16;
    private static final Pattern LINKED = Pattern.compile("(?:이고|하고|라서|라|이며|는데|지만|니까)\\s|,");
    private static final Pattern NEGATED =
            Pattern.compile(
                    "아니|아녜|아닌|않|없|안\\s*(?:돼|되|된|됩|들|나|써|쓰|해|하|맞|있)|(?<![가-힣])안\\s+(?!쪽|에)|못|말고|대신|제외|빼고|불가|마세|마시고|피하|피해|금지|삼가");
    private static final Pattern ONLY = Pattern.compile("^\\s*밖에\\s*안?");
    private static final Pattern NOT_SAID =
            Pattern.compile(
                    "인가요|이냐|냐고|냐는|일까|인지|나요|까요|는지|물어|물으|여쭤|문의|궁금|찾으시|찾는|원하시|보다|처럼|같은|(?<=\\S)같이|느낌|못지않|라면|으면");
    private static final Pattern ASKING = Pattern.compile("\\?|까요|나요|인가요");

    private static final Pattern DISCOUNT =
            Pattern.compile("\\s*(?:정도|나|이나|씩|을|를)?\\s*(?:추가\\s*|특별\\s*)?(?:할인|세일|dc|깎|저렴|싸게|싼|빼)");
    private static final Pattern DISCOUNTED = Pattern.compile("(?:할인|세일|쿠폰)(?:이|은|가|율은|율이)?\\s*$");
    private static final Pattern PRICE_TALK = Pattern.compile("가격|판매가|상품가|(?<!반)값(?!어치)");
    private static final Pattern BAND = Pattern.compile("\\s*대(?=$|[\\s,.!?]|예|에|로|의|니|라|인|이|면|입)");
    private static final Pattern BELOW =
            Pattern.compile(
                    "\\s*(?:[도이은을를]\\s*)?(?:안\\s*(?:되|돼|하|해|넘)|채\\s*안|이하|미만|아래|안쪽|이내|넘지\\s*않|밑)");
    private static final Pattern ABOVE = Pattern.compile("\\s*(?:[이을를]\\s*)?(?:넘|이상|초과)");
    private static final Pattern ABOUT = Pattern.compile("\\s*(?:정도|쯤|가량|남짓|내외)");
    private static final Pattern ABOUT_BEFORE = Pattern.compile("(?:약|대략|거의)\\s*$");
    private static final Pattern WAITING =
            Pattern.compile("방송|시작|기다|잠시|잠깐|이따|있다가|남았|뒤에|후에|마감|쉬|종료|함께|만나|퀴즈|채팅|댓글");
    private static final Pattern BUYING =
            Pattern.compile("드시는|드셔|쓰시는|사시|사면|사실|담으|담아|주문|구매|골라|고르|묶|질문|댓글|채팅|말씀");

    /** 판매 기록과 덤. 세는 말이어도 상품 정보에 있어야 한다. */
    private static final Pattern PROMISED =
            Pattern.compile("팔렸|팔린|팔았|판매\\s*(?:됐|된|돼|되었|량)|리뷰|후기|덤으로|사은품|증정|(?:같이|함께|더)\\s*드[려립릴]");

    private static final Pattern SOLD_OUT =
            Pattern.compile(
                    "품절(?:이에|이라|이고|이네|이죠|인데|입니|됐|되었|된\\s|\\s*상태)|(?:다|모두|전부|완전히?)\\s*(?:팔렸|팔려|나갔|나가서|소진)"
                            + "|매진(?:이에|이라|됐|되었|입니)|솔드\\s?아웃|재고(?:가|는|도)?\\s*(?:하나도\\s*|다\\s*)?(?:없|떨어)");
    private static final Pattern IN_STOCK =
            Pattern.compile(
                    "(?:살|구매하실|주문하실|구입하실|담으실|만나보실|가져가실|받으실)\\s*수\\s*있(?!나|냐|을까|는지|었)|(?:구매|주문|구입)\\s*(?:이|은)?\\s*(?:가능|돼요|됩니다)"
                            + "|재고(?:가|는|도)?\\s*(?:아직\\s*|많이\\s*|조금\\s*)?(?:있|넉넉|충분|여유|남아|남았)|(?:수량|물량)(?:이|은|도)?\\s*(?:아직\\s*)?(?:있|넉넉|충분|여유|남아|남았)"
                            + "|(?:아직|조금)\\s*남|남아\\s*있");

    /** 사 달라는 말. 상품 정보를 말한 것은 아니지만, 다 팔렸으면 틀린 말이다. */
    private static final Pattern BUY_NOW =
            Pattern.compile(
                    "(?:구매|주문|구입)\\s*(?:하세요|해\\s*주세요|해\\s*보세요|하시면\\s*(?:돼|됩)|주세요|서두르)|담아\\s*(?:주세요|두세요|보세요)|바로\\s*(?:출고|발송|보내)");

    private static final Pattern LEFT = Pattern.compile("남았|남아|재고|한정");
    private static final Pattern THERE_IS = Pattern.compile("있어요|있습니다|있고|있으니|있거든|남았|남아");

    private static final Pattern OFFERED =
            Pattern.compile("있|나와|나오|나옵|나온|준비|까지|부터|골라|고르|선택|색상|컬러|색깔|사이즈|구성|가지|이에요|예요|입니다|구매|주문");
    private static final Pattern WEARING =
            Pattern.compile("매치|코디|어울|받쳐|배경|조명|하늘은|눈처럼|평소|입으시는|입는\\s|입던|신으시는|신는\\s|신던");
    private static final Pattern LETTER_SIZE =
            Pattern.compile(
                    "(?<![a-z0-9가-힣-])(?:xs|s|m|l|xl|2xl|3xl|xxl|xxxl|free)(?![a-z0-9-]|\\s*(?:자|라인|극|코|당))"
                            + "|(?<![가-힣])(?:엑스\\s?스몰|스몰|미디[움엄]|투\\s?엑스\\s?라지|투엑스엘|엑스\\s?라지|엑스엘|라지|프리\\s?사이즈)|(?<![가-힣])(?:에스|엠|엘)(?=\\s*사이즈)");
    private static final Map<String, String> SIZE_NAMES =
            Map.ofEntries(
                    Map.entry("엑스스몰", "xs"),
                    Map.entry("스몰", "s"),
                    Map.entry("에스", "s"),
                    Map.entry("미디움", "m"),
                    Map.entry("미디엄", "m"),
                    Map.entry("엠", "m"),
                    Map.entry("라지", "l"),
                    Map.entry("엘", "l"),
                    Map.entry("엑스라지", "xl"),
                    Map.entry("엑스엘", "xl"),
                    Map.entry("투엑스라지", "2xl"),
                    Map.entry("투엑스엘", "2xl"),
                    Map.entry("xxl", "2xl"),
                    Map.entry("xxxl", "3xl"),
                    Map.entry("프리사이즈", "free"));
    private static final Pattern SIZE_LINE =
            Pattern.compile("\\n|;|[,/·]\\s*(?=(?:xs|s|m|l|xl|2xl|3xl|free)(?![a-z0-9]))");
    private static final Pattern STARTING_SIZE =
            Pattern.compile("\\s*([a-z0-9]{1,4})(?:\\s*사이즈)?(?=[\\s:：(])");
    // 뒤의 괄호나 쌍점, 함량을 건너뛰고 바로 앞의 이름. "돼지고기 12%(국산)"의 돼지고기다.
    private static final Pattern NAME_BEFORE =
            Pattern.compile("([가-힣]+)(?:\\s*[0-9.]+\\s*%)?[\\s:：(（]*$");
    private static final Pattern JOSA = Pattern.compile("(?<=.)(?:은|는|이|가|도|만|의|을|를)$");

    private static final Pattern STATING =
            Pattern.compile("(?:요|다|죠|고|며|지만|는데|니까|거든|네)[\\s.!~…]*$");
    private static final Pattern INVITING =
            Pattern.compile(
                    "\\?|궁금|물어|골라|고르|남겨|채팅|댓글|알려|말씀|보여|볼까|볼게|봐\\s*주|보세요|주세요|들어가|넘어가|이야기|얘기|소개|확인|준비되|기대|마음에|어떤|어떠");

    private final FactWords words;
    private final ProductEvidence product;
    private final List<Field> fields;
    private final List<Known> known = new ArrayList<>();
    private final Set<String> sizesSaid;
    private final String text;
    private boolean stated;

    private FactCheck(
            FactWords words, String text, ProductEvidence product, Map<String, String> answers) {
        this.words = words;
        this.text = text.toLowerCase(Locale.ROOT);
        this.product = product;
        this.fields = fieldsOf(product, answers);
        this.sizesSaid = sizesIn(this.text).stream().map(Said::value).collect(Collectors.toSet());
        fields.forEach(this::readNumbers);
    }

    /**
     * @param product 상품과 상관없는 말이면 {@code null}이다
     */
    static Found check(
            FactWords words, String text, ProductEvidence product, Map<String, String> answers) {
        FactCheck check = new FactCheck(words, text, product, answers);
        List<Blocked> blocked = new ArrayList<>();
        blocked.addAll(check.numbers());
        for (String clause : check.clauses()) {
            blocked.addAll(check.values(clause));
            blocked.addAll(check.choices(clause));
            blocked.addAll(check.options(clause));
            blocked.addAll(check.stock(clause));
            check.stated |=
                    words.nouns().matcher(clause).find()
                            && STATING.matcher(clause).find()
                            && !INVITING.matcher(clause).find();
        }
        check.stated |= check.text.contains("{가격}");
        // 다른 사실을 먼저 알린다. 고쳐 쓸 때 어느 칸을 볼지 알 수 있다.
        return blocked.stream()
                .filter(Objects::nonNull)
                .min((a, b) -> a.reason.compareTo(b.reason))
                .map(first -> new Found(first.reason, first.fact, true))
                .orElseGet(() -> new Found(null, null, check.stated));
    }

    /** 근거로 댈 수 있는 이름. */
    static Set<String> namesOf(ProductEvidence product, Map<String, String> answers) {
        Set<String> names =
                fieldsOf(product, answers).stream()
                        .map(Field::name)
                        .collect(Collectors.toCollection(HashSet::new));
        if (product != null) {
            names.add(nameOf(product, "stock"));
        }
        return names;
    }

    private static List<Field> fieldsOf(ProductEvidence product, Map<String, String> answers) {
        List<Field> fields = new ArrayList<>();
        if (product != null) {
            fields.add(field(product, "name", product.name()));
            fields.add(field(product, "price", product.price() + "원"));
            fields.add(field(product, "description", product.description()));
            fields.add(field(product, "색상", optionNames(product, ProductOption::color)));
            fields.add(field(product, "파는 크기", optionNames(product, ProductOption::size)));
            product.answers()
                    .forEach(answer ->
                            fields.add(
                                    new Field(
                                            nameOf(product, answer.label()),
                                            answer.key(),
                                            answer.value().toLowerCase(Locale.ROOT),
                                            answer.choice())));
        }
        answers.forEach((id, answer) ->
                fields.add(new Field(id, null, answer.toLowerCase(Locale.ROOT), null)));
        fields.removeIf(field -> field.text.isBlank());
        return fields;
    }

    private static Field field(ProductEvidence product, String name, String text) {
        return new Field(
                nameOf(product, name),
                null,
                Objects.requireNonNullElse(text, "").toLowerCase(Locale.ROOT),
                null);
    }

    private static String nameOf(ProductEvidence product, String field) {
        return "p%d.%s".formatted(product.id(), field);
    }

    private static String optionNames(
            ProductEvidence product, Function<ProductOption, String> name) {
        return product.options().stream()
                .map(name)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(", "));
    }

    private List<String> clauses() {
        return List.of(CLAUSE_END.split(text));
    }

    // 1. 숫자

    private void readNumbers(Field field) {
        for (String line : SIZE_LINE.split(field.text)) {
            Matcher start = STARTING_SIZE.matcher(line);
            // "M은 가슴둘레가 106cm"를 L의 줄과 견주지 않는다.
            if (!sizesSaid.isEmpty()
                    && start.lookingAt()
                    && sizesSold().contains(start.group(1))
                    && !sizesSaid.contains(start.group(1))) {
                continue;
            }
            for (Measure each : Measure.read(line)) {
                known.add(new Known(field, each, isDiscount(line, each)));
            }
        }
    }

    private static boolean isDiscount(String line, Measure measure) {
        return (measure.unit() == Unit.PERCENT || measure.unit() == Unit.WON)
                && (DISCOUNT.matcher(line.substring(measure.end())).lookingAt()
                        || DISCOUNTED.matcher(line.substring(0, measure.start())).find());
    }

    private List<Blocked> numbers() {
        List<Blocked> blocked = new ArrayList<>();
        for (Measure read : Measure.read(text)) {
            Measure said = resolve(read);
            // "400g밖에 안 돼요"는 400g이 맞다는 말이다.
            String after = near(ONLY.matcher(text.substring(said.end())).replaceFirst(""));
            boolean below = BELOW.matcher(after).lookingAt();
            if (isFree(said)
                    || NOT_SAID.matcher(after).find()
                    || !below && NEGATED.matcher(after).find()) {
                stated |= said.unit() != null && !said.unit().counts && !isFree(said);
                continue;
            }
            blocked.add(number(said, after));
        }
        return blocked;
    }

    private Measure resolve(Measure said) {
        // "250도 있어요"의 250은 온도가 아니라 신발의 크기다.
        if (said.unit() == Unit.TEMPERATURE && sellsShoeSizes() && isShoeSize(said)) {
            return said.as(null);
        }
        if (said.unit() != Unit.MILLI) {
            return said;
        }
        Measure length = said.as(Unit.LENGTH);
        return known.stream().noneMatch(each -> each.measure.sameAs(length))
                        && known.stream().anyMatch(each -> each.measure.unit() == Unit.VOLUME)
                ? said.as(Unit.VOLUME)
                : length;
    }

    /** "3분 뒤에 시작해요", "두 벌 사시면"은 상품의 사실이 아니다. */
    private boolean isFree(Measure said) {
        String clause = clauseAround(said);
        if (said.unit() == Unit.MINUTES) {
            return WAITING.matcher(clause).find();
        }
        return isCount(said, clause)
                && BUYING.matcher(clause).find()
                && !LEFT.matcher(clause).find();
    }

    /** 상품의 사실인지 알 수 없어, 상품 정보와 부딪칠 때만 막는 수. */
    private static boolean isCount(Measure said, String clause) {
        return said.unit() != null && said.unit().counts && !PROMISED.matcher(clause).find();
    }

    private String clauseAround(Measure said) {
        int from = 0;
        Matcher end = CLAUSE_END.matcher(text);
        while (end.find()) {
            if (end.start() >= said.end()) {
                return text.substring(from, end.start());
            }
            if (end.end() <= said.start()) {
                from = end.end();
            }
        }
        return text.substring(from);
    }

    private Blocked number(Measure said, String after) {
        Unit unit = said.unit();
        String clause = clauseAround(said);
        if (unit != null && unit.counts && LEFT.matcher(clause).find()) {
            return left(said, after, clause);
        }
        boolean discount = isDiscount(text, said);
        List<Known> same =
                known.stream()
                        .filter(each ->
                                each.discount == discount
                                        && (unit == null
                                                || each.measure.unit() == null
                                                || each.measure.unit() == unit))
                        .toList();
        List<Known> named =
                said.of().isEmpty()
                        ? List.of()
                        : same.stream().filter(each -> isSameName(each.measure, said)).toList();
        if (unit == null) {
            // 단위가 없으면 무엇의 수인지 알 때만 견준다.
            return named.isEmpty() || anyFits(named, said, after)
                    ? null
                    : new Blocked(Reason.MISMATCH, named.getFirst().field.name);
        }
        stated |= !isCount(said, clause);
        if (unit == Unit.WON && !discount && PRICE_TALK.matcher(clause).find()) {
            named = same.stream().filter(each -> each.field.name.endsWith(".price")).toList();
        }
        if (!named.isEmpty()) {
            return anyFits(named, said, after)
                    ? null
                    : new Blocked(Reason.MISMATCH, named.getFirst().field.name);
        }
        if (anyFits(same, said, after) || isCountOfOptions(said)) {
            return null;
        }
        return same.stream()
                .filter(each -> each.measure.unit() == unit)
                .findFirst()
                .map(each -> new Blocked(Reason.MISMATCH, each.field.name))
                .orElse(isCount(said, clause) ? null : new Blocked(Reason.UNSUPPORTED, null));
    }

    private boolean isSameName(Measure known, Measure said) {
        return known.isNamedLike(said)
                || words.groups().stream()
                        .flatMap(group -> group.words().stream())
                        .anyMatch(word ->
                                word.is().matcher(known.of()).find()
                                        && word.is().matcher(said.of()).find());
    }

    /** "색은 세 가지예요" */
    private boolean isCountOfOptions(Measure said) {
        return said.unit() == Unit.KIND
                && product != null
                && Stream.<Function<ProductOption, String>>of(
                                ProductOption::color, ProductOption::size)
                        .map(name -> product.options().stream().map(name).distinct().count())
                        .anyMatch(count -> count == said.written().longValue());
    }

    private boolean anyFits(List<Known> known, Measure said, String after) {
        return known.stream().anyMatch(each -> fits(each.measure, said, after));
    }

    /** "4만 원대", "5만 원이 안 돼요", "700g쯤"은 그 값이 아니라 범위다. */
    private boolean fits(Measure known, Measure said, String after) {
        if (known.unit() != said.unit()) {
            return known.sameAs(said);
        }
        BigDecimal real = known.value();
        BigDecimal value = said.value();
        if (BAND.matcher(after).lookingAt()) {
            BigDecimal step = BigDecimal.ONE.movePointLeft(value.stripTrailingZeros().scale());
            return real.compareTo(value) >= 0 && real.compareTo(value.add(step)) < 0;
        }
        if (BELOW.matcher(after).lookingAt()) {
            return real.compareTo(value) <= 0;
        }
        if (ABOVE.matcher(after).lookingAt()) {
            return real.compareTo(value) >= 0;
        }
        if (ABOUT.matcher(after).lookingAt()
                || ABOUT_BEFORE.matcher(text.substring(0, said.start())).find()) {
            return real.subtract(value).abs().compareTo(real.abs().multiply(new BigDecimal("0.1")))
                    <= 0;
        }
        return real.compareTo(value) == 0;
    }

    /** "세 벌 남았어요" */
    private Blocked left(Measure said, String after, String clause) {
        stated = true;
        if (product == null) {
            return new Blocked(Reason.UNSUPPORTED, null);
        }
        BigDecimal left =
                BigDecimal.valueOf(scope(clause).stream().mapToLong(ProductOption::stock).sum());
        Measure real = new Measure(said.unit(), left, left, "", 0, 0);
        return fits(real, said, after)
                ? null
                : new Blocked(Reason.MISMATCH, nameOf(product, "stock"));
    }

    // 2. 정해진 값

    private List<Blocked> values(String clause) {
        List<Blocked> blocked = new ArrayList<>();
        for (Group group : words.groups()) {
            for (Word word : group.words()) {
                Matcher said = word.say().matcher(clause);
                while (said.find()) {
                    String after = clause.substring(said.end());
                    if (!group.claims().matcher(after).lookingAt()) {
                        continue;
                    }
                    stated = true;
                    if (isClaimed(clause, after)) {
                        blocked.add(
                                value(group, word, nameBefore(clause.substring(0, said.start()))));
                    }
                }
            }
        }
        return blocked;
    }

    private Blocked value(Group group, Word word, String of) {
        List<Field> written =
                fields.stream()
                        .filter(field -> field.key != null && group.fields().contains(field.key))
                        .toList();
        // "돼지고기는 미국산"을 "돼지고기 12%(국산), 밀(미국산)"과 견준다.
        List<Field> named =
                of.isEmpty()
                        ? List.of()
                        : written.stream()
                                .filter(field -> !valuesOf(group, field.text, of).isEmpty())
                                .toList();
        if (!named.isEmpty()) {
            return named.stream().anyMatch(field -> valuesOf(group, field.text, of).contains(word))
                    ? null
                    : new Blocked(Reason.MISMATCH, named.getFirst().name);
        }
        boolean known =
                fields.stream()
                        .anyMatch(field -> {
                            Matcher is = word.is().matcher(field.text);
                            while (is.find()) {
                                if (!NEGATED.matcher(near(field.text.substring(is.end()))).find()) {
                                    return true;
                                }
                            }
                            return false;
                        });
        if (known || written.isEmpty()) {
            return null;
        }
        // questions.yml이 아니라 이 묶음에 적은 차례로 고른다. 충전재가 없는 상품이면 소재다.
        return group.fields().stream()
                .flatMap(key -> written.stream().filter(field -> field.key.equals(key)))
                .findFirst()
                .map(field -> new Blocked(Reason.MISMATCH, field.name))
                .orElseThrow();
    }

    /** 이 이름에 적힌 값들. */
    private static List<Word> valuesOf(Group group, String text, String of) {
        return group.words().stream()
                .filter(word -> {
                    Matcher is = word.is().matcher(text);
                    while (is.find()) {
                        if (nameBefore(text.substring(0, is.start())).equals(of)) {
                            return true;
                        }
                    }
                    return false;
                })
                .toList();
    }

    private static String nameBefore(String text) {
        Matcher name = NAME_BEFORE.matcher(text);
        return name.find() ? JOSA.matcher(name.group(1)).replaceFirst("") : "";
    }

    private List<Blocked> choices(String clause) {
        List<Blocked> blocked = new ArrayList<>();
        words.choices()
                .forEach((key, choices) -> {
                    for (Choice choice : choices) {
                        Matcher said = choice.say().matcher(clause);
                        if (!said.find()) {
                            continue;
                        }
                        stated = true;
                        String after = clause.substring(said.end());
                        // "방수 돼요"의 '돼'까지 찾는 말에 들어 있어, 아니라는 말은 찾은 말 속에서도 본다.
                        if (choice.negative()
                                ? !ASKING.matcher(clause).find()
                                : isClaimed(clause, after)
                                        && !NEGATED.matcher(said.group()).find()) {
                            blocked.add(choice(key, choice));
                        }
                        return;
                    }
                });
        return blocked;
    }

    private Blocked choice(String key, Choice said) {
        return fields.stream()
                .filter(field -> key.equals(field.key) && field.choice != null)
                .filter(field -> !said.means().contains(field.choice))
                .findFirst()
                .map(field -> new Blocked(Reason.MISMATCH, field.name))
                .orElse(null);
    }

    // 3. 파는 색과 크기

    private record Said(String value, int end) {}

    private List<Blocked> options(String clause) {
        if (product == null || !OFFERED.matcher(clause).find()) {
            return List.of();
        }
        List<Blocked> blocked = new ArrayList<>();
        String colors = optionNames(product, ProductOption::color).toLowerCase(Locale.ROOT);
        if (!colors.isEmpty() && !WEARING.matcher(clause).find()) {
            for (Word color : words.colors()) {
                Matcher said = color.say().matcher(clause);
                if (said.find()) {
                    stated = true;
                    if (isOffered(clause, said.end())
                            && fields.stream()
                                    .noneMatch(field -> color.is().matcher(field.text).find())) {
                        blocked.add(new Blocked(Reason.MISMATCH, nameOf(product, "색상")));
                    }
                }
            }
        }
        Set<String> sold = sizesSold();
        if (!sold.isEmpty()) {
            for (Said size : sizesIn(clause)) {
                boolean worn =
                        WEARING.matcher(near(clause.substring(size.end))).find()
                                || clause.contains("평소");
                stated |= !worn;
                if (!worn && isOffered(clause, size.end) && !sold.contains(size.value)) {
                    blocked.add(new Blocked(Reason.MISMATCH, nameOf(product, "파는 크기")));
                }
            }
        }
        return blocked;
    }

    /** "S랑 M은 없어요"처럼 늘어놓은 뒤의 아니라는 말도 본다. */
    private static boolean isOffered(String clause, int end) {
        String after = clause.substring(end);
        return !ASKING.matcher(clause).find()
                && !NEGATED.matcher(after).find()
                && !NOT_SAID.matcher(after).find();
    }

    private Set<String> sizesSold() {
        return product == null
                ? Set.of()
                : product.options().stream()
                        .map(ProductOption::size)
                        .filter(Objects::nonNull)
                        .map(FactCheck::sizeOf)
                        .collect(Collectors.toSet());
    }

    private static String sizeOf(String written) {
        String size =
                written.toLowerCase(Locale.ROOT)
                        .replaceAll("\\s", "")
                        .replaceAll("(?<=.)(?:mm|사이즈|호|cm|인치)$", "");
        return SIZE_NAMES.getOrDefault(size, size);
    }

    private boolean sellsShoeSizes() {
        return sizesSold().stream().anyMatch(size -> size.matches("[0-9]{3}"));
    }

    private static boolean isShoeSize(Measure measure) {
        return measure.written().toPlainString().matches("[12][0-9][05]|3[0-2][05]");
    }

    private List<Said> sizesIn(String clause) {
        List<Said> said = new ArrayList<>();
        Set<String> sold = sizesSold();
        if (sellsShoeSizes()) {
            // 신발처럼 크기가 세 자리 수인 상품. 가격이나 무게로 적은 수는 뺀다.
            for (Measure each : Measure.read(clause)) {
                if (isShoeSize(each)
                        && (each.unit() == null
                                || each.unit() == Unit.TEMPERATURE
                                || each.unit() == Unit.LENGTH
                                        && each.value().compareTo(each.written()) == 0)) {
                    said.add(new Said(each.written().toPlainString(), each.end()));
                }
            }
            return said;
        }
        if (sold.stream().noneMatch(SIZE_NAMES::containsValue)) {
            return said;
        }
        Matcher letters = LETTER_SIZE.matcher(clause);
        while (letters.find()) {
            said.add(new Said(sizeOf(letters.group()), letters.end()));
        }
        return said;
    }

    // 4. 재고

    private List<Blocked> stock(String clause) {
        if (ASKING.matcher(clause).find()) {
            return List.of();
        }
        boolean soldOut = SOLD_OUT.matcher(clause).find();
        boolean notSoldOut =
                clause.contains("품절") && NEGATED.matcher(after(clause, "품절")).find()
                        || clause.contains("매진") && NEGATED.matcher(after(clause, "매진")).find();
        boolean inStock = IN_STOCK.matcher(clause).find() || notSoldOut;
        stated |= soldOut || inStock;
        if (product == null) {
            return List.of();
        }
        List<ProductOption> scope = scope(clause);
        boolean one = scope.size() < product.options().size();
        boolean buyable = scope.stream().anyMatch(option -> option.stock() > 0);
        inStock |= BUY_NOW.matcher(clause).find();
        inStock |= one && THERE_IS.matcher(clause).find() && !NEGATED.matcher(clause).find();
        boolean wrong = soldOut && !notSoldOut ? buyable : inStock && !buyable;
        return wrong ? List.of(new Blocked(Reason.MISMATCH, nameOf(product, "stock"))) : List.of();
    }

    private static String after(String clause, String word) {
        return near(clause.substring(clause.indexOf(word) + word.length()));
    }

    /** 말한 색과 크기의 조합. 말하지 않았거나 팔지 않는 색이나 크기면 모두이고, 둘 다 팔지만 짝이 없으면 비어 있다. */
    private List<ProductOption> scope(String clause) {
        Set<String> sizes = sizesIn(clause).stream().map(Said::value).collect(Collectors.toSet());
        Set<String> colors =
                product.options().stream()
                        .map(ProductOption::color)
                        .filter(Objects::nonNull)
                        .filter(color -> isColorSaid(color.toLowerCase(Locale.ROOT), clause))
                        .collect(Collectors.toSet());
        List<ProductOption> said =
                product.options().stream()
                        .filter(option ->
                                sizes.isEmpty()
                                        || option.size() == null
                                        || sizes.contains(sizeOf(option.size())))
                        .filter(option ->
                                colors.isEmpty()
                                        || option.color() == null
                                        || colors.contains(option.color()))
                        .toList();
        boolean noSuchPair = !colors.isEmpty() && sizesSold().containsAll(sizes);
        return said.isEmpty() && !noSuchPair ? product.options() : said;
    }

    private boolean isColorSaid(String color, String clause) {
        return color.length() > 1 && clause.contains(color)
                || words.colors().stream()
                        .anyMatch(word ->
                                word.say().matcher(clause).find()
                                        && word.is().matcher(color).find());
    }

    private static boolean isClaimed(String clause, String after) {
        String near = near(after);
        return !ASKING.matcher(clause).find()
                && !NEGATED.matcher(near).find()
                && !NOT_SAID.matcher(near).find();
    }

    /** 바로 뒤의 말. 다른 이야기로 이어지면 거기서 자르되, "아니라"와 "아니고"는 남긴다. */
    private static String near(String after) {
        String near = after.substring(0, Math.min(NEAR, after.length()));
        Matcher linked = LINKED.matcher(near);
        return linked.find() ? near.substring(0, linked.end()) : near;
    }
}
