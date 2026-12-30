package com.tcomuse.product;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 재고를 따로 두고 파는 조합 하나(R-809). 색이나 크기로 나누지 않으면 그 칸은 {@code null}이다. */
public record ProductOption(
        @Size(max = 30, message = "색은 30자까지 쓸 수 있습니다.")
                @Pattern(regexp = "\\P{Cntrl}*", message = "색을 다시 확인해 주세요.")
                String color,
        @Size(max = 30, message = "크기는 30자까지 쓸 수 있습니다.")
                @Pattern(regexp = "\\P{Cntrl}*", message = "크기를 다시 확인해 주세요.")
                String size,
        @NotNull(message = "재고를 적어 주세요.")
                @Min(value = 0, message = "재고는 0개부터 적을 수 있습니다.")
                @Max(value = MAX_STOCK, message = "재고는 10만 개까지 적을 수 있습니다.")
                Integer stock) {

    static final int MAX_STOCK = 100_000;

    /** 옵션({@code product_options o})을 부르는 말을 읽는 SQL. "아이보리 / M"이고, 나누지 않았으면 비어 있다. */
    public static final String NAME = "NULLIF(concat_ws(' / ', o.color, o.size), '')";

    public ProductOption {
        color = blankToNull(color);
        size = blankToNull(size);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
