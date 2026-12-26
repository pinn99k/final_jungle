package com.tcomuse.product;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 상품을 올릴 때 적는 것. 소재, 세탁 방법, 사이즈표는 비워도 된다. */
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
        @Size(max = 2000, message = "사이즈표는 2,000자까지 쓸 수 있습니다.") String sizeGuide) {}
