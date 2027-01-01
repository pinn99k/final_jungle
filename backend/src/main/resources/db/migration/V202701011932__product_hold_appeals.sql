-- 기존 판매 중지 건은 사유가 자유 입력이므로 분류를 추정하지 않는다.
ALTER TABLE product_review_actions ADD COLUMN category TEXT
    CHECK (category IS NULL OR (decision = 'HOLD' AND category IN ('MISLEADING','IMAGE_MISMATCH','PROHIBITED','OTHER')));

CREATE TABLE product_hold_appeals (
    action_id BIGINT PRIMARY KEY REFERENCES product_review_actions(id),
    explanation TEXT NOT NULL CHECK (length(btrim(explanation)) BETWEEN 1 AND 1000),
    photos UUID[] NOT NULL CHECK (cardinality(photos) <= 3),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','RESTORED','KEPT')),
    reviewer_id BIGINT REFERENCES members(id),
    decided_at TIMESTAMPTZ,
    reason TEXT CHECK (length(btrim(reason)) BETWEEN 1 AND 300),
    CHECK ((status = 'PENDING' AND reviewer_id IS NULL AND decided_at IS NULL AND reason IS NULL)
        OR (status <> 'PENDING' AND reviewer_id IS NOT NULL AND decided_at IS NOT NULL
            AND reason IS NOT NULL AND cardinality(photos) = 0))
);
