package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * 상품을 올릴 때 적는 것. 종류가 없으면 이름과 태그로만 찾을 수 있다.
 *
 * @param details 종류마다 달리 묻는 것의 답. 무엇을 꼭 적어야 하는지는 {@link ProductForm}이 정한다
 */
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
        @Size(max = 5000, message = "설명은 5,000자까지 쓸 수 있습니다.") String description,
        Long kindId,
        @Size(max = 10, message = "태그는 10개까지 달 수 있습니다.") List<@NotNull String> tags,
        Map<String, JsonNode> details) {

    ProductRequest {
        tags = tags == null ? List.of() : tags;
        details = details == null ? Map.of() : details;
    }
}
