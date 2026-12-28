-- 상품 누름과 장면 보기(결정 #278). broadcast_events에 적으면 손님이 누른 상품이 '지금 소개 중'으로 읽힌다.
CREATE TABLE broadcast_clicks (
    -- 화면이 누를 때마다 붙인 번호. 다시 보내도 한 줄만 남는다.
    id UUID PRIMARY KEY,
    broadcast_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    type VARCHAR(30) NOT NULL,
    visitor_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    offset_ms BIGINT NOT NULL,
    CONSTRAINT fk_broadcast_clicks_product
        FOREIGN KEY (broadcast_id, product_id) REFERENCES broadcast_products (broadcast_id, product_id),
    CONSTRAINT ck_broadcast_clicks_type CHECK (type IN ('PRODUCT_CLICKED', 'SCENE_VIEWED')),
    CONSTRAINT ck_broadcast_clicks_offset CHECK (offset_ms >= 0)
);

CREATE INDEX ix_broadcast_clicks_product ON broadcast_clicks (broadcast_id, product_id);
