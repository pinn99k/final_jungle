-- 장바구니. 한 줄이 '이 사람이 이 옵션을 몇 개 담았다'이고, 빼거나 사면 지운다. docs/erd.md 2장.
CREATE TABLE cart_items (
    buyer_id     BIGINT  NOT NULL REFERENCES members (id),
    option_id    BIGINT  NOT NULL REFERENCES product_options (id),
    -- 마지막으로 담은 방송. 상품 화면에서 담았으면 비어 있다.
    broadcast_id BIGINT  REFERENCES broadcasts (id),
    quantity     INTEGER NOT NULL,
    PRIMARY KEY (buyer_id, option_id),
    CONSTRAINT ck_cart_items_quantity CHECK (quantity BETWEEN 1 AND 99)
);
