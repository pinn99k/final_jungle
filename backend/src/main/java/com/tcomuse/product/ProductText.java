package com.tcomuse.product;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.stream.Stream;

/**
 * 태그를 추천받으려고 보내는, 지금까지 적은 글. 아직 다 적지 않았을 수 있어 모두 비워도 된다.
 *
 * <p>관리 방법은 받지 않는다. 빠는 법이지 상품의 성질이 아니라서, "세제로 세탁"의 '제로'처럼 엉뚱한 근거만 된다.
 */
record ProductText(
        @Size(max = 100, message = "이름은 100자까지 쓸 수 있습니다.") String name,
        @Size(max = 500, message = "소재는 500자까지 쓸 수 있습니다.") String material,
        @Size(max = 2000, message = "사이즈표는 2,000자까지 쓸 수 있습니다.") String sizeGuide,
        Long kindId,
        @Size(max = 10, message = "태그는 10개까지 달 수 있습니다.") List<@NotNull String> tags) {

    ProductText {
        tags = tags == null ? List.of() : tags;
    }

    /** 적은 칸만, 화면에 놓인 순서대로. */
    List<String> written() {
        return Stream.of(name, material, sizeGuide)
                .filter(text -> text != null && !text.isBlank())
                .toList();
    }
}
