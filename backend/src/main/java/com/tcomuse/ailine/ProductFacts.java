package com.tcomuse.ailine;

import static com.tcomuse.ailine.Wording.COLOR_TALK;
import static com.tcomuse.ailine.Wording.LETTER_SIZE;
import static com.tcomuse.ailine.Wording.SIZE_TALK;

import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.ailine.Measure.Unit;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 견줄 상품 정보. 칸마다의 글과, 파는 색과 크기와 재고. */
final class ProductFacts {

    /** 상품 정보의 칸 하나. */
    record Field(String name, String key, String text, String choice) {}

    record Blocked(Reason reason, String fact) {}

    record Said(String value, int end) {}

    /** 이불과 침대의 크기 */
    private static final Pattern BED_SIZE =
            Pattern.compile("(?<![가-힣])(?:슈퍼\\s?싱글|싱글|더블|퀸|라지\\s?킹|킹)(?=[은는이도과와에,.\\s]|으로|사이즈|$)");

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
                    Map.entry("프리사이즈", "free"),
                    Map.entry("프리", "free"));

    private final FactWords words;
    private final ProductEvidence product;
    private final List<Field> fields;

    ProductFacts(FactWords words, ProductEvidence product, Map<String, String> answers) {
        this.words = words;
        this.product = product;
        this.fields = fieldsOf(product, answers);
    }

    ProductEvidence product() {
        return product;
    }

    List<Field> fields() {
        return fields;
    }

    /** 근거로 댈 수 있는 이름. */
    Set<String> names() {
        Set<String> names =
                fields.stream().map(Field::name).collect(Collectors.toCollection(HashSet::new));
        if (product != null) {
            names.add(nameOf("stock"));
        }
        return names;
    }

    String nameOf(String field) {
        return nameOf(product, field);
    }

    String optionNames(Function<ProductOption, String> name) {
        return optionNames(product, name);
    }

    static List<Field> fieldsOf(ProductEvidence product, Map<String, String> answers) {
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

    static Field field(ProductEvidence product, String name, String text) {
        return new Field(
                nameOf(product, name),
                null,
                Objects.requireNonNullElse(text, "").toLowerCase(Locale.ROOT),
                null);
    }

    static String nameOf(ProductEvidence product, String field) {
        return "p%d.%s".formatted(product.id(), field);
    }

    static String optionNames(ProductEvidence product, Function<ProductOption, String> name) {
        return product.options().stream()
                .map(name)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(", "));
    }

    /**
     * "색은 네 가지예요"
     *
     * @param fits 말한 수에 맞는 개수인가
     */
    Blocked kinds(String clause, LongPredicate fits) {
        if (COLOR_TALK.matcher(clause).find()) {
            return kinds(ProductOption::color, "색상", fits);
        }
        return SIZE_TALK.matcher(clause).find() ? kinds(ProductOption::size, "파는 크기", fits) : null;
    }

    Blocked kinds(Function<ProductOption, String> name, String field, LongPredicate fits) {
        long all = product.options().stream().map(name).filter(Objects::nonNull).distinct().count();
        long left =
                product.options().stream()
                        .filter(option -> option.stock() > 0)
                        .map(name)
                        .filter(Objects::nonNull)
                        .distinct()
                        .count();
        return all == 0 || fits.test(all) || fits.test(left)
                ? null
                : new Blocked(Reason.MISMATCH, nameOf(product, field));
    }

    Set<String> sizesSold() {
        return product == null
                ? Set.of()
                : product.options().stream()
                        .map(ProductOption::size)
                        .filter(Objects::nonNull)
                        .map(ProductFacts::sizeOf)
                        .collect(Collectors.toSet());
    }

    static String sizeOf(String written) {
        String size =
                written.toLowerCase(Locale.ROOT)
                        .replaceAll("\\s", "")
                        .replaceAll("(?<=.)(?:mm|사이즈|호|cm|인치)$", "");
        return SIZE_NAMES.getOrDefault(size, size);
    }

    boolean sellsShoeSizes() {
        return sizesSold().stream().anyMatch(size -> size.matches("[0-9]{3}"));
    }

    static boolean isShoeSize(Measure measure) {
        return measure.written().toPlainString().matches("[12][0-9][05]|3[0-2][05]");
    }

    List<Said> sizesIn(String clause) {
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
        boolean beds = sold.stream().anyMatch(size -> BED_SIZE.matcher(size).matches());
        if (!beds && sold.stream().noneMatch(SIZE_NAMES::containsValue)) {
            return said;
        }
        Matcher letters = (beds ? BED_SIZE : LETTER_SIZE).matcher(clause);
        while (letters.find()) {
            said.add(new Said(sizeOf(letters.group()), letters.end()));
        }
        return said;
    }

    /** 말한 색과 크기의 조합. 말하지 않았거나 팔지 않는 색이나 크기면 모두이고, 둘 다 팔지만 짝이 없으면 비어 있다. */
    List<ProductOption> scope(String clause) {
        return scope(clause, Set.of());
    }

    Set<String> colorsIn(String clause) {
        return product.options().stream()
                .map(ProductOption::color)
                .filter(Objects::nonNull)
                .filter(color -> isColorSaid(color.toLowerCase(Locale.ROOT), clause))
                .collect(Collectors.toSet());
    }

    /**
     * @param otherwise 여기서 색을 말하지 않았을 때의 색. "브라운은 240이 세 켤레, 250이 여덟 켤레"의 브라운이다
     */
    List<ProductOption> scope(String clause, Set<String> otherwise) {
        Set<String> sizes = sizesIn(clause).stream().map(Said::value).collect(Collectors.toSet());
        Set<String> own = colorsIn(clause);
        Set<String> colors = own.isEmpty() ? otherwise : own;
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

    boolean isColorSaid(String color, String clause) {
        return color.length() > 1 && clause.contains(color)
                || words.colors().stream()
                        .anyMatch(word ->
                                word.say().matcher(clause).find()
                                        && word.is().matcher(color).find());
    }
}
