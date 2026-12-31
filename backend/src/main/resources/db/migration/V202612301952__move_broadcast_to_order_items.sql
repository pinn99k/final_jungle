-- 장바구니에서 여러 방송의 상품을 한 번에 주문한다. 어느 방송에서 샀는지는 주문이 아니라 상품마다 다르다(결정 #270).
ALTER TABLE order_items
    ADD COLUMN broadcast_id BIGINT REFERENCES broadcasts (id),
    ADD COLUMN offset_ms BIGINT,
    ADD CONSTRAINT ck_order_items_broadcast CHECK ((broadcast_id IS NULL) = (offset_ms IS NULL));

UPDATE order_items i SET broadcast_id = o.broadcast_id, offset_ms = o.offset_ms
FROM orders o WHERE o.id = i.order_id;

CREATE INDEX ix_order_items_broadcast ON order_items (broadcast_id, offset_ms);

-- orders의 두 칸은 이제 쓰지 않는다. 배포한 뒤 옛 코드로 되돌려야 할 때 주문이 막히지 않게 다음 마이그레이션에서 지운다.
COMMENT ON COLUMN orders.broadcast_id IS '쓰지 않는다. order_items.broadcast_id를 본다';
COMMENT ON COLUMN orders.offset_ms IS '쓰지 않는다. order_items.offset_ms를 본다';
