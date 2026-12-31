-- 토스 테스트 결제(R-815). docs/erd.md 2장, 결정 docs/adr.md #336.
-- 이미 있는 주문은 결제 없이 끝난 것이라 모두 끝난 주문(PAID)으로 둔다. 배포를 되돌렸을 때 앞 버전이 넣는 주문도 같다.
ALTER TABLE orders ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'PAID';
ALTER TABLE orders ADD COLUMN pay_until TIMESTAMPTZ;
-- 결제하지 않으면 장바구니에 돌려놓을지.
ALTER TABLE orders ADD COLUMN from_cart BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE orders ADD CONSTRAINT ck_orders_status CHECK (status IN ('PENDING', 'PAID', 'UNPAID'));
ALTER TABLE orders ADD CONSTRAINT ck_orders_pay_until CHECK (status <> 'PENDING' OR pay_until IS NOT NULL);

CREATE TABLE payments (
    order_id      BIGINT       PRIMARY KEY REFERENCES orders (id),
    -- 토스에 보내는 주문 번호. 우리 주문 번호는 짧고 짐작할 수 있어 따로 만든다.
    toss_order_id UUID         NOT NULL,
    status        VARCHAR(20)  NOT NULL,
    -- 토스가 만든 결제 번호. 승인을 부탁하기 전에 적는다.
    payment_key   VARCHAR(200),
    -- 토스에 마지막으로 물은 때.
    asked_at      TIMESTAMPTZ,
    paid_at       TIMESTAMPTZ,
    failure       TEXT,
    CONSTRAINT uq_payments_toss_order UNIQUE (toss_order_id),
    CONSTRAINT uq_payments_key UNIQUE (payment_key),
    CONSTRAINT ck_payments_status CHECK (status IN ('READY', 'CONFIRMING', 'PAID', 'FAILED')),
    CONSTRAINT ck_payments_asked CHECK (
        status NOT IN ('CONFIRMING', 'PAID') OR (payment_key IS NOT NULL AND asked_at IS NOT NULL)),
    CONSTRAINT ck_payments_paid CHECK ((status = 'PAID') = (paid_at IS NOT NULL)),
    CONSTRAINT ck_payments_failure CHECK ((status = 'FAILED') = (failure IS NOT NULL))
);

-- 끝나지 않은 결제만 몇 초마다 찾는다.
CREATE INDEX ix_payments_open ON payments (status) WHERE status IN ('READY', 'CONFIRMING');

-- 취소 한 번에 환불 한 번.
CREATE TABLE refunds (
    cancellation_id BIGINT      PRIMARY KEY REFERENCES order_cancellations (id),
    order_id        BIGINT      NOT NULL REFERENCES payments (order_id),
    amount          INTEGER     NOT NULL,
    -- 토스에 마지막으로 부탁한 때와, 다음에 부탁할 때.
    asked_at        TIMESTAMPTZ NOT NULL,
    next_ask_at     TIMESTAMPTZ NOT NULL,
    -- 부탁했다가 돌려주지 못한 횟수.
    attempts        INTEGER     NOT NULL DEFAULT 0,
    refunded_at     TIMESTAMPTZ,
    -- 더 부탁하지 않기로 한 까닭. 돌려주지 못했으니 사람이 봐야 한다.
    failure         TEXT,
    CONSTRAINT ck_refunds_amount CHECK (amount > 0),
    CONSTRAINT ck_refunds_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_refunds_terminal CHECK (refunded_at IS NULL OR failure IS NULL)
);

CREATE INDEX ix_refunds_order ON refunds (order_id);
CREATE INDEX ix_refunds_open ON refunds (next_ask_at) WHERE refunded_at IS NULL AND failure IS NULL;
