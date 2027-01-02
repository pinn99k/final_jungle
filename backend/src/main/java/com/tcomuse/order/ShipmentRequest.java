package com.tcomuse.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

record ShipmentRequest(
        @NotNull
                @Size(max = 30)
                @Pattern(
                        regexp = "(?=.*[가-힣a-zA-Z])[가-힣a-zA-Z0-9]+(?: [가-힣a-zA-Z0-9]+)*",
                        message = "택배사 이름을 확인해 주세요.")
                String carrier,
        @NotNull
                @Size(min = 6, max = 40)
                @Pattern(
                        regexp = "(?=.*[0-9])[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*",
                        message = "송장 번호를 확인해 주세요.")
                String trackingNumber,
        @NotNull @Size(min = 1, max = 20) List<@Valid @NotNull Item> items) {

    record Item(@Positive long orderItemId, @Min(1) @Max(99) int quantity) {}

    /** 취소로 바뀔 수 있으므로 총수량만 맞거나 일부 품목만 맞아도 거절한다. */
    boolean matches(SellerOrder order) {
        List<Item> expected =
                order.items().stream()
                        .filter(item -> item.remaining() > 0)
                        .map(item -> new Item(item.id(), item.remaining()))
                        .toList();
        return items.size() == expected.size() && items.containsAll(expected);
    }
}
