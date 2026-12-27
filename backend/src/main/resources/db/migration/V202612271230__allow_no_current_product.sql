-- 다음 상품으로 넘기지 않고 설명만 끝낼 수 있다. 이때는 상품이 빈 PRODUCT_CHANGED를 남긴다.
ALTER TABLE broadcast_events
    DROP CONSTRAINT ck_broadcast_events_product,
    ADD CONSTRAINT ck_broadcast_events_product
        CHECK (type = 'PRODUCT_CHANGED' OR product_id IS NULL);
