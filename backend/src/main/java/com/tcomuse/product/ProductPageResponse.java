package com.tcomuse.product;

import com.tcomuse.product.ProductCatalogQuery.Placed;
import java.util.List;

/**
 * 상품 목록의 한 묶음.
 *
 * @param nextBefore 이어서 읽을 때 {@code before}로 보낼 자리. 더 없으면 {@code null}이다
 */
record ProductPageResponse(List<ProductCardResponse> products, String nextBefore) {

    /** {@code found}는 더 있는지 알 수 있게 {@code size}보다 하나 많이 읽은 것이다. */
    static ProductPageResponse of(List<Placed> found, int size) {
        List<ProductCardResponse> products =
                found.stream().limit(size).map(Placed::product).toList();
        return new ProductPageResponse(
                products, found.size() <= size ? null : found.get(size - 1).place().toString());
    }
}
