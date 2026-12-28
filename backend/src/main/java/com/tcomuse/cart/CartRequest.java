package com.tcomuse.cart;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

final class CartRequest {

    private CartRequest() {}

    /**
     * 담기. 뺀 것을 되돌릴 때도 쓴다.
     *
     * @param broadcastId 방송을 보면서 담았으면 그 방송
     */
    record Add(
            @NotNull(message = "옵션 번호가 필요합니다.") Long optionId,
            Long broadcastId,
            @NotNull(message = "수량이 필요합니다.")
                    @Min(value = 1, message = "1개부터 담을 수 있습니다.")
                    @Max(value = 99, message = "99개까지 담을 수 있습니다.")
                    Integer quantity) {}

    record Change(
            @NotNull(message = "수량이 필요합니다.")
                    @Min(value = 1, message = "1개부터 담을 수 있습니다.")
                    @Max(value = 99, message = "99개까지 담을 수 있습니다.")
                    Integer quantity) {}
}
