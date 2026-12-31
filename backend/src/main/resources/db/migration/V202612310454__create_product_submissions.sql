CREATE TABLE product_submissions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES members(id),
    request_id UUID NOT NULL,
    name TEXT NOT NULL,
    fingerprint TEXT NOT NULL,
    payload JSONB,
    photos UUID[],
    verdict TEXT NOT NULL CHECK (verdict IN ('MATCH','MISMATCH','ANIMAL','UNCERTAIN','UNAVAILABLE')),
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewer_id BIGINT REFERENCES members(id),
    decided_at TIMESTAMPTZ,
    reason TEXT,
    product_id BIGINT UNIQUE REFERENCES products(id),
    UNIQUE (company_id, request_id),
    CHECK ((status = 'PENDING' AND payload IS NOT NULL AND photos IS NOT NULL
            AND cardinality(photos) BETWEEN 1 AND 10 AND decided_at IS NULL AND reviewer_id IS NULL)
        OR (status <> 'PENDING' AND payload IS NULL AND photos IS NULL AND decided_at IS NOT NULL
            AND (reviewer_id IS NOT NULL OR (verdict = 'MATCH' AND status = 'APPROVED')))),
    CHECK ((status = 'APPROVED') = (product_id IS NOT NULL)),
    CHECK ((status = 'REJECTED') = (reason IS NOT NULL))
);
CREATE INDEX ix_submissions_pending ON product_submissions (id) WHERE status = 'PENDING';
CREATE INDEX ix_submissions_company ON product_submissions (company_id, id) WHERE status <> 'APPROVED';
-- 공개 사진 조회가 상품 수만큼 느려지지 않게 한다.
CREATE INDEX ix_products_image_url ON products (image_url);
CREATE INDEX ix_products_extra_images ON products USING gin (extra_image_urls);
