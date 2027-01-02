-- 찜한 상품. 한 줄이 '이 소비자가 이 상품을 언제 얼마일 때 찜했다'이고, 해제하면 지운다. docs/erd.md 2장.
CREATE TABLE product_wishes (
    member_id    BIGINT      NOT NULL REFERENCES members (id),
    product_id   BIGINT      NOT NULL REFERENCES products (id),
    wished_price INTEGER     NOT NULL,
    wished_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (member_id, product_id),
    CONSTRAINT ck_product_wishes_price CHECK (wished_price > 0)
);

CREATE INDEX idx_product_wishes_member_wished_at
    ON product_wishes (member_id, wished_at DESC, product_id DESC);
