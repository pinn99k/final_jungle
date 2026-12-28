package com.tcomuse.search;

import java.util.List;
import java.util.Set;

/** 손님이 말한 크기와 기업이 옵션에 적은 크기를 같은 모양으로 맞춘다. */
final class Sizes {

    /**
     * 옵션 {@code o}의 크기를 맞추는 SQL. 기업이 적은 "260 mm"와 "M사이즈"는 260과 m이다. 색인 ix_product_options_size와 식이
     * 같아야 한다.
     */
    static final String OF_OPTION =
            "regexp_replace(replace(lower(o.size), ' ', ''), '(mm|인치|사이즈|호)$', '')";

    private static final List<Set<String>> SAME =
            List.of(
                    Set.of("s", "스몰"),
                    Set.of("m", "미디움", "미디엄"),
                    Set.of("l", "라지"),
                    Set.of("xl", "엑스라지"),
                    Set.of("2xl", "xxl", "투엑스라지"),
                    Set.of("3xl", "xxxl"),
                    Set.of("free", "프리"),
                    Set.of("ss", "슈퍼싱글"),
                    Set.of("싱글"),
                    Set.of("더블"),
                    Set.of("q", "퀸"),
                    Set.of("k", "킹"));

    private Sizes() {}

    /** 이 말이 크기일 때 견줄 말들. 크기로 쓰는 모양이 아니면 비어 있다. */
    static Set<String> of(String word) {
        String size = word.replaceAll("(mm|인치|호)$", "");
        return SAME.stream()
                .filter(same -> same.contains(size))
                .findFirst()
                .orElse(size.matches("[0-9]{1,3}[a-z]{0,2}|[a-z]{1,3}") ? Set.of(size) : Set.of());
    }

    /** 크기로만 쓰는 말인지. "led"는 옵션에서 찾아보기는 하지만 크기라고 보지 않는다. */
    static boolean isSize(String word) {
        return !of(word).isEmpty()
                && (Character.isDigit(word.charAt(0))
                        || SAME.stream().anyMatch(same -> same.contains(word)));
    }
}
