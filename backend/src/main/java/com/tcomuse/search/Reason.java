package com.tcomuse.search;

import com.tcomuse.search.ProductSearchQuery.Hit;
import java.util.ArrayList;
import java.util.List;

/** 왜 나왔는지 한 줄(R-103). 기업이 등록한 것 가운데 손님이 찾은 것만 적어, 없는 이유를 지어내지 않는다. */
final class Reason {

    private Reason() {}

    static String of(Hit product, Understood wanted, boolean similar) {
        String kind = product.kind() == null ? "상품" : product.kind();
        if (product.kind() != null && product.narrow() && !wanted.narrow().isEmpty()) {
            kind = wanted.narrow().getFirst();
        }
        List<String> matched =
                wanted.tags().stream().filter(tag -> wanted.onTag(tag, product)).toList();
        List<String> words = new ArrayList<>();
        if (similar) {
            words.add("찾는 것과 비슷한");
        }
        if (!matched.isEmpty()) {
            words.add(String.join(", ", matched));
        }
        List<String> colors = wanted.colors().stream().filter(product.colors()::contains).toList();
        if (!colors.isEmpty()) {
            words.add(String.join(", ", colors));
        }
        words.add(kind);
        StringBuilder reason =
                new StringBuilder(String.join(" ", words))
                        .append(endsWithVowel(kind) ? "예요." : "이에요.");
        List<String> inName = wordsInName(product, wanted);
        if (!inName.isEmpty()) {
            reason.append(" 이름에 '").append(String.join("', '", inName));
            reason.append(endsWithVowel(inName.getLast()) ? "'가" : "'이").append(" 있어요.");
        }
        List<String> named = new ArrayList<>(wanted.names());
        if (product.front()) {
            wanted.fronts().forEach(front -> named.add(front.same().getFirst()));
        }
        if (!named.isEmpty()) {
            reason.append(" '").append(String.join("', '", named)).append("'도 맞아요.");
        }
        List<String> measured = new ArrayList<>();
        if (!wanted.price().equals(Price.ANY)) {
            measured.add("가격");
        }
        if (!wanted.specs().sizes().isEmpty()) {
            measured.add("크기");
        }
        if (wanted.specs().amount() != null) {
            measured.add(wanted.specs().amount().unit().equals("g") ? "무게" : "용량");
        }
        if (!measured.isEmpty()) {
            reason.append(" ").append(String.join(", ", measured)).append("도 맞아요.");
        }
        return reason.toString();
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

    // 한글은 받침이 없는 글자가 28개마다 하나씩 온다.
    private static boolean endsWithVowel(String word) {
        char last = word.charAt(word.length() - 1);
        return last >= '가' && last <= '힣' && (last - '가') % 28 == 0;
    }
}
