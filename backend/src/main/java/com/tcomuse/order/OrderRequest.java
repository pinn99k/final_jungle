package com.tcomuse.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 살 것.
 *
 * @param fromCart 장바구니에 담긴 것을 산다. 사면 장바구니에서 빠진다. 보내지 않으면 거짓이다
 */
record OrderRequest(
        boolean fromCart,
        @NotNull(message = "살 것이 없습니다.")
                @Size(min = 1, max = 20, message = "한 번에 1가지부터 20가지까지 살 수 있습니다.")
                List<@Valid @NotNull(message = "살 것이 비어 있습니다.") Item> items) {

    /**
     * 살 것 하나.
     *
     * @param broadcastId 이 상품을 산 방송. 비어 있으면 방송과 상관없이 샀다
     * @param unitPrice 화면에서 본 가격. 낼 돈을 계산할 때는 쓰지 않는다
     */
    record Item(
            @NotNull(message = "옵션 번호가 필요합니다.") Long optionId,
            Long broadcastId,
            @NotNull(message = "수량이 필요합니다.")
                    @Min(value = 1, message = "1개부터 살 수 있습니다.")
                    @Max(value = 99, message = "99개까지 살 수 있습니다.")
                    Integer quantity,
            @NotNull(message = "본 가격이 필요합니다.") Integer unitPrice) {}
}
