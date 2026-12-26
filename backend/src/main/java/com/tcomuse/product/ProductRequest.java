package com.tcomuse.product;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 상품을 올릴 때 적는 것. 이름, 가격, 재고가 아닌 것은 비워도 된다. 종류가 없으면 이름과 태그로만 찾을 수 있다. */
record ProductRequest(
        @NotBlank(message = "이름을 적어 주세요.") @Size(max = 100, message = "이름은 100자까지 쓸 수 있습니다.")
                String name,
        @NotNull(message = "가격을 적어 주세요.")
                @Min(value = 1, message = "가격은 1원부터 적을 수 있습니다.")
                @Max(value = 10_000_000, message = "가격은 1,000만 원까지 적을 수 있습니다.")
                Integer price,
        @NotNull(message = "재고를 적어 주세요.")
                @Min(value = 1, message = "재고는 1개부터 적을 수 있습니다.")
                @Max(value = 100_000, message = "재고는 10만 개까지 적을 수 있습니다.")
                Integer stock,
        @Size(max = 500, message = "소재는 500자까지 쓸 수 있습니다.") String material,
        @Size(max = 500, message = "세탁 방법은 500자까지 쓸 수 있습니다.") String care,
        @Size(max = 2000, message = "사이즈표는 2,000자까지 쓸 수 있습니다.") String sizeGuide,
        Long kindId,
        String color,
        @Size(max = 10, message = "태그는 10개까지 달 수 있습니다.") List<@NotNull String> tags) {

    ProductRequest {
        tags = tags == null ? List.of() : tags;
    }
}
