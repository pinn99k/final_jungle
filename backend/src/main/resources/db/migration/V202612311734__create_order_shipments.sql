-- 결제와 취소는 원래 주문에 남기고, 준비하기 시작한 기업만 한 줄씩 둔다.
CREATE TABLE order_shipments (
    order_id        BIGINT      NOT NULL REFERENCES orders (id),
    company_id      BIGINT      NOT NULL REFERENCES members (id),
    prepared_at     TIMESTAMPTZ NOT NULL,
    carrier         VARCHAR(30),
    tracking_number VARCHAR(40),
    shipped_at      TIMESTAMPTZ,
    PRIMARY KEY (order_id, company_id),
    CONSTRAINT ck_order_shipments_sent CHECK (
        (carrier IS NULL AND tracking_number IS NULL AND shipped_at IS NULL) OR
        (carrier IS NOT NULL AND tracking_number IS NOT NULL AND shipped_at IS NOT NULL)
    )
);
