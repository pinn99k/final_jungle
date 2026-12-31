package com.tcomuse.ailine;

import com.tcomuse.ailine.Measure.Unit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 상품 정보의 수로 계산하면 나오는 값. "12알씩 네 봉지면 48알", "두 세트면 29,800원"을 견줄 때 쓴다.
 *
 * <p>아무 수나 곱하고 나누지 않는다. 상품 하나에 몇 봉지가 들었는지, 한 봉지에 얼마가 들었는지 상품 정보에 적혀 있을 때만 계산하고, 같은 단위에 서로 다른 수가 적혀
 * 있으면 계산하지 않는다.
 */
final class Sums {

    /** 한 봉지에 12알 */
    private record Per(Unit one, Unit unit, BigDecimal value) {}

    /** 상품 하나를 세는 말. 안에 몇 개가 들었는지 적혀 있지 않으면 하나가 상품 하나다. */
    static final Set<Unit> WHOLE =
            EnumSet.of(
                    Unit.SET,
                    Unit.PIECE,
                    Unit.CLOTHES,
                    Unit.SHEET,
                    Unit.PAIR,
                    Unit.PACK,
                    Unit.BOX,
                    Unit.BOTTLE);

    private static final Set<Unit> ADDED = EnumSet.of(Unit.WEIGHT, Unit.VOLUME, Unit.CALORIE);

    private static final Pattern PER =
            Pattern.compile(
                    "[)]?\\s*(?:에|당|의|마다|은|는|이|가|기준)?\\s*[(:]?\\s*(?:안에\\s*)?(?:[가-힣]{1,6}\\s+)?");
    private static final Pattern TIMES = Pattern.compile("\\s*(?:씩|짜리)?\\s*(?:[×x*]\\s*)?");
    private static final Pattern RANGE = Pattern.compile("\\s*(?:[~–-]|에서|부터|이상)");

    private final Map<Unit, BigDecimal> totals = new EnumMap<>(Unit.class);
    private final BigDecimal price;
    private final BigDecimal regularPrice;

    /**
     * @param contents 상품 하나에 든 것을 적은 글(이름, 구성품, 용량, 수량). 몇 봉지인지는 여기서만 읽는다
     * @param all 모든 상품 정보. 한 봉지에 얼마인지는 여기서 읽는다
     * @param regularPrice 정가. 적혀 있지 않으면 {@code null}이다
     */
    Sums(List<String> contents, List<String> all, long price, BigDecimal regularPrice) {
        this.price = BigDecimal.valueOf(price);
        this.regularPrice = regularPrice;
        List<Per> pers = all.stream().flatMap(text -> persIn(text).stream()).distinct().toList();
        Set<Unit> unclear = EnumSet.noneOf(Unit.class);
        for (String text : contents) {
            for (Measure each : countsIn(text)) {
                BigDecimal before = totals.putIfAbsent(each.unit(), each.value());
                if (before != null && before.compareTo(each.value()) != 0) {
                    unclear.add(each.unit());
                }
            }
        }
        unclear.forEach(totals::remove);
        multiply(pers);
        // 48알이 나온 다음에 "한 알에 35g"을 곱한다.
        multiply(pers);
        totals.put(Unit.WON, this.price);
    }

    private void multiply(List<Per> pers) {
        Map<Unit, BigDecimal> found = new EnumMap<>(Unit.class);
        Set<Unit> unclear = EnumSet.noneOf(Unit.class);
        for (Per per : pers) {
            BigDecimal many = totals.get(per.one);
            if (many == null || totals.containsKey(per.unit)) {
                continue;
            }
            BigDecimal total = many.multiply(per.value);
            BigDecimal before = found.putIfAbsent(per.unit, total);
            if (before != null && before.compareTo(total) != 0) {
                unclear.add(per.unit);
            }
        }
        unclear.forEach(found::remove);
        totals.putAll(found);
    }

    /**
     * @param of 몇 개의 값인가. "두 세트에 29,800원"의 두 세트다. 없으면 {@code null}이고 상품 하나의 값이다
     * @return 계산할 수 없으면 {@code null}이다
     */
    BigDecimal of(Unit unit, Measure of) {
        BigDecimal total = totals.get(unit);
        if (total == null || of == null || of.unit() == unit) {
            return total;
        }
        BigDecimal inOne = totals.get(of.unit());
        if (inOne != null && of.unit() != Unit.WON) {
            if (unit == Unit.WON
                    && of.unit().counts
                    && of.value().compareTo(BigDecimal.ONE) != 0
                    && of.value().remainder(inOne).signum() != 0) {
                // 네 봉지 묶음을 두 봉지만 팔지는 않는다.
                return null;
            }
            return total.multiply(of.value()).divide(inOne, 4, RoundingMode.HALF_UP);
        }
        return WHOLE.contains(of.unit()) ? total.multiply(of.value()) : null;
    }

    /** "21봉에 18,900원"의 21봉처럼 상품에 든 수도, 그 배수도 아닌가. */
    boolean isUnlike(Measure count) {
        BigDecimal inOne = totals.get(count.unit());
        return inOne != null
                && count.value().compareTo(BigDecimal.ONE) != 0
                && count.value().remainder(inOne).signum() != 0;
    }

    /**
     * "한 잔에 945원"처럼 상품에 든 것 하나의 값
     *
     * @param unit 세는 말. 모르는 말이면 {@code null}이고, 상품에 든 것을 세는 말이 하나뿐일 때만 안다
     */
    BigDecimal priceOfOne(Unit unit) {
        List<BigDecimal> counts =
                totals.entrySet().stream()
                        .filter(each -> unit == null ? each.getKey().counts : each.getKey() == unit)
                        .map(Map.Entry::getValue)
                        .toList();
        return counts.size() == 1 ? price.divide(counts.getFirst(), 4, RoundingMode.HALF_UP) : null;
    }

    /** 정가에서 얼마나 내렸나. 정가가 적혀 있지 않으면 {@code null}이다. */
    BigDecimal discount(Unit unit) {
        if (regularPrice == null || regularPrice.compareTo(price) <= 0) {
            return null;
        }
        BigDecimal down = regularPrice.subtract(price);
        return unit == Unit.WON
                ? down
                : down.movePointRight(2).divide(regularPrice, 4, RoundingMode.HALF_UP);
    }

    /** 상품 하나에 든 수. "이불 1개, 베개 커버 2개"처럼 여러 가지를 적은 것은 묶음이 아니라서 읽지 않는다. */
    private static List<Measure> countsIn(String text) {
        List<Measure> read = Measure.read(text);
        List<Measure> counts = new ArrayList<>();
        for (int i = 0; i < read.size(); i++) {
            Measure each = read.get(i);
            // "4봉지(한 봉지에 12알)"의 한 봉지와 12알은 한 봉지의 이야기다.
            boolean one = i + 1 < read.size() && isPer(each, read.get(i + 1), text);
            boolean inOne = i > 0 && isPer(read.get(i - 1), each, text);
            boolean inEach = i + 1 < read.size() && isEach(each, read.get(i + 1), text);
            if (each.unit() != null && each.unit().counts && !one && !inOne && !inEach) {
                counts.add(each);
            }
        }
        return counts.size() == 1
                        && counts.getFirst().written().compareTo(BigDecimal.ONE) > 0
                        && !isRange(counts.getFirst(), text)
                ? counts
                : List.of();
    }

    private static List<Per> persIn(String text) {
        List<Measure> read = Measure.read(text);
        List<Per> pers = new ArrayList<>();
        for (int i = 1; i < read.size(); i++) {
            Measure one = read.get(i - 1);
            Measure next = read.get(i);
            if (isRange(one, text) || isRange(next, text)) {
                continue;
            }
            if (isPer(one, next, text)) {
                pers.add(new Per(one.unit(), next.unit(), next.value()));
            } else if (i > 1
                    && isPer(read.get(i - 2), one, text)
                    && isAdded(next)
                    && next.unit() != one.unit()
                    && next.unit() != read.get(i - 2).unit()
                    && PER.matcher(text.substring(one.end(), next.start())).matches()) {
                // "한 봉지 450g에 만두 15개"
                pers.add(new Per(read.get(i - 2).unit(), next.unit(), next.value()));
            } else if (isEach(one, next, text)) {
                pers.add(new Per(next.unit(), one.unit(), one.value()));
            }
        }
        return pers;
    }

    private static boolean isPer(Measure one, Measure next, String text) {
        return one.unit() != null
                && one.unit().counts
                && one.written().compareTo(BigDecimal.ONE) == 0
                && isAdded(next)
                && next.unit() != one.unit()
                && PER.matcher(text.substring(one.end(), next.start())).matches();
    }

    /** "130g × 5봉", "500g 2팩", "12알씩 4봉지" */
    private static boolean isEach(Measure one, Measure next, String text) {
        String between = text.substring(one.end(), next.start());
        return isAdded(one)
                && next.unit() != null
                && next.unit().counts
                && one.unit() != next.unit()
                && TIMES.matcher(between).matches()
                && !(between.isBlank() && one.unit().counts);
    }

    private static boolean isAdded(Measure each) {
        return each.unit() != null && (each.unit().counts || ADDED.contains(each.unit()));
    }

    /** "20~25알"은 하나로 정해진 수가 아니다. */
    private static boolean isRange(Measure each, String text) {
        return RANGE.matcher(text.substring(each.end())).lookingAt()
                || text.substring(0, each.start()).stripTrailing().matches("(?s).*[0-9]\\s*[~–-]");
    }
}
