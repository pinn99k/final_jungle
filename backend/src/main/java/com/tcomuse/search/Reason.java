package com.tcomuse.search;

import com.tcomuse.search.ProductSearchQuery.Hit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** 손님에게 보이는 글. 왜 나왔는지(R-103)와, 무엇을 못 찾았는지(R-104)다. 기업이 등록한 것 가운데 손님이 찾은 것만 적어, 없는 이유를 지어내지 않는다. */
final class Reason {

    private Reason() {}

    /**
     * @param asked 손님이 말한 색. 다 맞는 것이 없어 색을 풀었어도 여기에는 있다
     */
    static String of(Hit product, Understood wanted, List<String> asked, boolean similar) {
        String kind = product.kind() == null ? "상품" : product.kind();
        if (product.kind() != null && product.narrow() && !wanted.narrow().isEmpty()) {
            kind = narrowOf(product, wanted);
        }
        List<String> matched =
                wanted.tags().stream().filter(tag -> wanted.onTag(tag, product)).toList();
        List<String> words = new ArrayList<>();
        if (product.opposite() != null) {
            // "롱패딩"에 숏패딩을 주면서 비슷하다고만 하지 않는다.
            if (wanted.opposite().narrow().contains(product.opposite())) {
                kind = product.opposite();
            } else {
                words.add(product.opposite());
            }
        } else if (similar) {
            words.add("찾는 것과 비슷한");
        }
        if (!matched.isEmpty()) {
            words.add(String.join(", ", matched));
        }
        List<String> colors = asked.stream().filter(product.colors()::contains).toList();
        if (!colors.isEmpty()) {
            words.add(String.join(", ", colors));
        }
        words.add(kind);
        StringBuilder reason =
                new StringBuilder(String.join(" ", words)).append(particle(kind, "이에요.", "예요."));
        List<String> inName = wordsInName(product, wanted);
        if (!inName.isEmpty()) {
            reason.append(" 이름에 '").append(String.join("', '", inName));
            reason.append("'").append(particle(inName.getLast(), "이", "가")).append(" 있어요.");
        }
        List<String> named = new ArrayList<>(wanted.names());
        if (product.front()) {
            wanted.fronts().forEach(front -> named.add(front.same().getFirst()));
        }
        if (!named.isEmpty()) {
            reason.append(" '").append(String.join("', '", named)).append("'도 맞아요.");
        }
        if (!product.measured().isEmpty()) {
            reason.append(" ").append(String.join(", ", product.measured()));
            // 비슷하다고 한 뒤에 "도 맞아요"라고 하면 다 맞는 것처럼 들린다.
            String as = particle(product.measured().getLast(), "은", "는");
            reason.append(similar ? as : "도").append(" 맞아요.");
        }
        if (!wanted.not().allergens().isEmpty()) {
            String names = names(wanted.not().allergens());
            reason.append(" 적힌 재료에 ")
                    .append(names)
                    .append(particle(names, "이", "가"))
                    .append(" 없어요.");
        }
        return reason.toString();
    }

    private static String names(List<Allergen> allergens) {
        return allergens.stream().map(Allergen::name).collect(Collectors.joining(", "));
    }

    /**
     * 먹으면 안 되는 재료를 말했을 때(#215). 글은 모두 임시다. 말하지 않았으면 {@code null}이다.
     *
     * <p>적히지 않은 것을 없다고 하지 않는다. 아몬드와 캐슈너트는 법으로 꼭 적는 재료가 아니다.
     */
    static String caution(Understood wanted, boolean isFound) {
        List<Allergen> allergens = wanted.not().allergens();
        if (allergens.isEmpty()) {
            return wanted.not().unknown().stream().anyMatch(Allergen::isAllergy)
                    ? "무슨 알레르기인지 알아듣지 못했어요. 사기 전에 재료를 꼭 확인해 주세요."
                    : null;
        }
        String names = names(allergens);
        String written = names + particle(names, "이", "가") + " 적힌 상품";
        if (isFound) {
            return written + "은 뺐어요. 안 적혀 있어도 들어 있을 수 있으니 사기 전에 재료를 꼭 확인해 주세요.";
        }
        return wanted.kinds().isEmpty()
                ? written + "은 뺄게요. 무엇을 찾는지도 함께 적어 주세요."
                : written + "과 재료를 적지 않은 상품을 빼니 남은 것이 없어요.";
    }

    /** "롱패딩" 뒤에 "코트"를 더 찾으면 코트에는 코트라고, "딸기" 뒤에 "사과"를 더 찾으면 사과에는 사과라고 적는다. */
    private static String narrowOf(Hit product, Understood wanted) {
        if (wanted.wholeKinds().isEmpty() && !wanted.manyNarrow()) {
            return wanted.narrow().getFirst();
        }
        // "풋사과"처럼 붙여 쓴 이름에서도 찾는다.
        String name = product.name().replace(" ", "").toLowerCase(Locale.ROOT);
        return wanted.narrow().stream()
                .filter(word ->
                        product.tags().contains(word)
                                || product.nameWords().contains(word)
                                || word.length() > 1 && name.contains(word))
                .findFirst()
                .orElse(product.kind());
    }

    /** 알아듣지 못해 빼고 찾은 말. 없으면 {@code null}이다. */
    static String ignored(Understood wanted) {
        if (wanted.ignored().isEmpty()) {
            return null;
        }
        String kind =
                wanted.narrow().isEmpty()
                        ? String.join(" ", wanted.kindWords())
                        : wanted.narrow().getFirst();
        if (kind.isEmpty()) {
            return "'%s'%s 알아듣지 못해서 빼고 찾았어요."
                    .formatted(
                            String.join("', '", wanted.ignored()),
                            particle(wanted.ignored().getLast(), "은", "는"));
        }
        // "신발로", "양말로"처럼 ㄹ 받침 뒤에는 '으'가 붙지 않는다.
        String as = finalConsonant(kind) == 8 ? "로" : particle(kind, "으로", "로");
        return "'%s'%s 알아듣지 못해서 %s%s 찾았어요."
                .formatted(
                        String.join("', '", wanted.ignored()),
                        particle(wanted.ignored().getLast(), "은", "는"),
                        kind,
                        as);
    }

    /**
     * 종류의 일부("롱패딩")를 찾았는데 하나도 없을 때. 있으면 {@code null}이다.
     *
     * @param first 맨 앞의 상품. 하나라도 있으면 그 상품이 맨 앞에 온다
     */
    static String missing(Understood wanted, Hit first) {
        if (wanted.narrow().isEmpty() || first.narrow() || !wanted.unknown().isEmpty()) {
            return null;
        }
        String asked = wanted.narrow().getFirst();
        String others = first.kind() == null ? "상품" : first.kind();
        return "%s%s%s 지금 없어요. 다른 %s%s 보여드릴게요."
                .formatted(
                        // 검은색 롱패딩만 없을 때 롱패딩이 없다고 하면 거짓말이 된다.
                        wanted.onlyKind() ? "" : "딱 맞는 ",
                        asked,
                        particle(asked, "은", "는"),
                        others,
                        particle(others, "을", "를"));
    }

    /** 등록하지 않아 이름에서 찾은 것. */
    private static List<String> wordsInName(Hit product, Understood wanted) {
        List<String> words = new ArrayList<>();
        if (product.kind() == null && !wanted.kindWords().isEmpty()) {
            words.add(String.join(" ", wanted.kindWords()));
        }
        wanted.tags().stream()
                .filter(tag -> !wanted.onTag(tag, product))
                .flatMap(tag -> wanted.inName(tag, product).stream())
                .filter(word -> !words.contains(word))
                .forEach(words::add);
        return words;
    }

    private static String particle(String word, String afterConsonant, String afterVowel) {
        return finalConsonant(word) == 0 ? afterVowel : afterConsonant;
    }

    /** 마지막 글자를 읽을 때 나는 받침이 몇 번째인지. 받침이 없으면 0이다. "s25"는 "오", "wool"은 "엘"로 끝난다. */
    private static int finalConsonant(String word) {
        char last = word.charAt(word.length() - 1);
        if (last >= '가' && last <= '힣') {
            return (last - '가') % 28;
        }
        if ("lr178".indexOf(last) >= 0) {
            return 8;
        }
        return "mn036".indexOf(last) >= 0 ? 1 : 0;
    }
}
