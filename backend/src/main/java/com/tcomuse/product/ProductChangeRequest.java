package com.tcomuse.product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;

/**
 * 올린 상품에서 바꿀 것. {@code from}은 바꾸기 전에 화면에 보이던 값이고, {@code to}와 같으면 보내지 않은 것으로 본다.
 *
 * @param price 가격을 그대로 두면 {@code null}이다
 * @param stocks 재고를 바꿀 옵션만 담는다
 */
record ProductChangeRequest(
        @Valid Price price,
        @Size(max = 100, message = "한 번에 옵션 100개까지 바꿀 수 있습니다.")
                List<@NotNull(message = "바꿀 재고가 비어 있습니다.") @Valid Stock> stocks) {

    ProductChangeRequest {
        price = price == null || Objects.equals(price.from(), price.to()) ? null : price;
        stocks =
                stocks == null
                        ? List.of()
                        : stocks.stream()
                                .filter(stock ->
                                        stock == null || !Objects.equals(stock.from(), stock.to()))
                                .toList();
    }

    record Price(
            @NotNull(message = "본 가격이 필요합니다.") Integer from,
            @NotNull(message = "가격을 적어 주세요.")
                    @Min(value = 1, message = "가격은 1원부터 적을 수 있습니다.")
                    @Max(value = 10_000_000, message = "가격은 1,000만 원까지 적을 수 있습니다.")
                    Integer to) {}

    record Stock(
            @NotNull(message = "옵션 번호가 필요합니다.") Long optionId,
            @NotNull(message = "본 재고가 필요합니다.") @Min(value = 0, message = "본 재고는 0개부터입니다.")
                    Integer from,
            @NotNull(message = "재고를 적어 주세요.")
                    @Min(value = 0, message = "재고는 0개부터 적을 수 있습니다.")
                    @Max(value = ProductOption.MAX_STOCK, message = "재고는 10만 개까지 적을 수 있습니다.")
                    Integer to) {}
}
