package com.tcomuse.product;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** 기업이 올린 상품 하나. {@code stock}은 모든 옵션의 재고를 더한 것이다. */
record MyProductResponse(long id, String name, String imageUrl, int price, int stock) {
    @JsonProperty("modelUrl")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    String modelUrl() {
        return ProductFile.modelUrl(imageUrl);
    }
}
