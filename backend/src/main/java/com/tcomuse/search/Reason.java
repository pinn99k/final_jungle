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
        List<String> matched = wanted.tags().stream().filter(product.tags()::contains).toList();
        List<String> words = new ArrayList<>();
        if (similar) {
            words.add("찾는 것과 비슷한");
        }
        if (!matched.isEmpty()) {
            words.add(String.join(", ", matched));
        }
        if (product.color() != null && wanted.colors().contains(product.color())) {
            words.add(product.color());
        }
        words.add(kind);
        StringBuilder reason =
                new StringBuilder(String.join(" ", words))
                        .append(endsWithVowel(kind) ? "예요." : "이에요.");
        if (product.kind() == null && !wanted.kindWords().isEmpty()) {
            String word = String.join(" ", wanted.kindWords());
            reason.append(" 이름에 '").append(word).append(endsWithVowel(word) ? "'가" : "'이");
            reason.append(" 있어요.");
        }
        List<String> named = new ArrayList<>(wanted.names());
        if (product.front()) {
            wanted.fronts().forEach(front -> named.add(front.same().getFirst()));
        }
        if (!named.isEmpty()) {
            reason.append(" '").append(String.join("', '", named)).append("'도 맞아요.");
        }
        if (!wanted.price().equals(Price.ANY)) {
            reason.append(" 가격도 맞아요.");
        }
        return reason.toString();
    }

    // 한글은 받침이 없는 글자가 28개마다 하나씩 온다.
    private static boolean endsWithVowel(String word) {
        char last = word.charAt(word.length() - 1);
        return last >= '가' && last <= '힣' && (last - '가') % 28 == 0;
    }
}
