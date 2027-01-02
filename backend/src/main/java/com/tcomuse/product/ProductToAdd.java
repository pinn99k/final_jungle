package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 확인을 마쳐 저장하기만 하면 되는 상품.
 *
 * @param colors 옵션에 적은 색을 손님이 찾는 말로 바꾼 것
 * @param photosHash 사진의 내용과 순서로 만든 값. 같은 번호로 다시 보낼 때 사진이 바뀌었는지 본다
 */
record ProductToAdd(
        String name,
        int price,
        List<ProductOption> options,
        String description,
        Long kindId,
        List<String> colors,
        List<String> tags,
        ProductDetails details,
        String photosHash,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean hasModel) {

    static ProductToAdd of(
            ProductRequest written,
            ProductDetails details,
            List<String> colors,
            List<String> tags,
            String photosHash,
            boolean hasModel) {
        return new ProductToAdd(
                written.name().strip(),
                written.price(),
                written.options(),
                blankToNull(written.description()),
                written.kindId(),
                colors,
                tags,
                details,
                photosHash,
                hasModel);
    }

    // 적지 않은 것은 비워 둔다. AI가 빈 글을 근거로 쓰지 않는다.
    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
