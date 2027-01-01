-- 중지하더라도 기존 주문과 방송이 참조하는 상품과 재고는 남긴다.
ALTER TABLE products ADD COLUMN review_held BOOLEAN NOT NULL DEFAULT false;

CREATE VIEW published_products AS
    SELECT * FROM products WHERE NOT review_held;

CREATE TABLE product_review_actions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    submission_id BIGINT NOT NULL REFERENCES product_submissions(id),
    reviewer_id BIGINT NOT NULL REFERENCES members(id),
    decision TEXT NOT NULL CHECK (decision IN ('HOLD', 'RESTORE')),
    reason TEXT NOT NULL CHECK (length(btrim(reason)) BETWEEN 1 AND 300),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

CREATE INDEX ix_review_actions_submission ON product_review_actions (submission_id, id DESC);
CREATE INDEX ix_submissions_decided ON product_submissions (status, decided_at DESC, id DESC)
    WHERE status <> 'PENDING';
CREATE INDEX ix_products_review_held ON products (id) WHERE review_held;
CREATE INDEX ix_submissions_company_all ON product_submissions (company_id, id DESC);
