ALTER TABLE product_submissions
    ADD COLUMN appeal_of BIGINT UNIQUE REFERENCES product_submissions(id),
    ADD COLUMN appeal_text TEXT,
    ADD COLUMN appeal_decision_reason TEXT,
    ADD CONSTRAINT valid_product_appeal CHECK (
        (appeal_of IS NULL AND appeal_text IS NULL AND appeal_decision_reason IS NULL)
        OR (appeal_of IS NOT NULL AND appeal_of <> id
            AND appeal_text IS NOT NULL AND length(btrim(appeal_text)) BETWEEN 1 AND 1000
            AND (status = 'PENDING' OR reviewer_id IS NOT NULL)
            AND ((status = 'APPROVED') = (appeal_decision_reason IS NOT NULL))
            AND (appeal_decision_reason IS NULL OR length(btrim(appeal_decision_reason)) BETWEEN 1 AND 300))
    );
