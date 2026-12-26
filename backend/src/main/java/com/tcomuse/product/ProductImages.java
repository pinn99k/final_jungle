package com.tcomuse.product;

import java.util.Optional;
import java.util.UUID;

/** 상품 사진을 두는 곳. 저장하거나 읽지 못하면 {@code IMAGE_UNAVAILABLE}로 알린다. */
interface ProductImages {

    void save(UUID id, byte[] jpeg);

    /** 없는 사진이면 비어 있다. */
    Optional<byte[]> find(UUID id);
}
