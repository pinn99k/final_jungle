-- 이전 검수 결과와 상태 제약은 유지하고 운영자에게 보이는 보류 사유만 늘린다.
ALTER TABLE product_submissions
    DROP CONSTRAINT product_submissions_verdict_check,
    ADD CONSTRAINT product_submissions_verdict_check
        CHECK (verdict IN ('MATCH', 'MISMATCH', 'ANIMAL', 'UNCERTAIN', 'UNAVAILABLE',
                           'PROHIBITED', 'RESTRICTED', 'QUALITY'));
