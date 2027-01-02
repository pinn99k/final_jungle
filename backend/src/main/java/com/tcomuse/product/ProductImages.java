package com.tcomuse.product;

import java.util.List;
import java.util.Optional;

/** 상품 사진과 3D 파일을 두는 곳. 저장하거나 읽지 못하면 {@code IMAGE_UNAVAILABLE}로 알린다. */
interface ProductImages {

    void save(ProductFile id, byte[] bytes);

    /** 상품에 쓰지 않게 된 파일을 치운다. 못 치워도 등록 결과를 바꾸지 않는다. */
    void delete(List<ProductFile> ids);

    /** 없는 파일이면 비어 있다. */
    Optional<byte[]> find(ProductFile id);
}
