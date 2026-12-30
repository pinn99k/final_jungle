package com.tcomuse.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 한 주문 안에서 취소할 것. 산 수보다 적게 적으면 그만큼만 취소한다. */
record CancelRequest(
        @NotNull(message = "취소할 것이 없습니다.")
                @Size(min = 1, max = 20, message = "한 번에 1가지부터 20가지까지 취소할 수 있습니다.")
                List<@Valid @NotNull(message = "취소할 것이 비어 있습니다.") Item> items) {

    /** {@code orderItemId}는 상품 번호가 아니라 내 주문에 나오는 {@code items[].id}다. */
    record Item(
            @NotNull(message = "주문 상품 번호가 필요합니다.") Long orderItemId,
            @NotNull(message = "수량이 필요합니다.")
                    @Min(value = 1, message = "1개부터 취소할 수 있습니다.")
                    @Max(value = 99, message = "99개까지 취소할 수 있습니다.")
                    Integer quantity) {}
}
