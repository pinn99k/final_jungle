package com.tcomuse.product;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 상품 사진을 두는 곳. 저장하거나 읽지 못하면 {@code IMAGE_UNAVAILABLE}로 알린다. */
interface ProductImages {

    void save(UUID id, byte[] jpeg);

    /** 상품에 쓰지 않게 된 사진을 치운다. 못 치워도 알리지 않는다. 남은 사진은 어느 화면에도 보이지 않는다. */
    void delete(List<UUID> ids);

    /** 없는 사진이면 비어 있다. */
    Optional<byte[]> find(UUID id);
}
