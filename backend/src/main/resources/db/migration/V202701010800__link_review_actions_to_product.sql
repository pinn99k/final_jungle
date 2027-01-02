-- 검수 도입 전 상품에도 같은 중지 이력을 남긴다. 기존 조치의 번호와 시각은 유지한다.
ALTER TABLE product_review_actions ADD COLUMN product_id BIGINT REFERENCES products(id);
UPDATE product_review_actions a
SET product_id = s.product_id
FROM product_submissions s
WHERE a.submission_id = s.id;
ALTER TABLE product_review_actions ALTER COLUMN product_id SET NOT NULL;
ALTER TABLE product_review_actions DROP COLUMN submission_id;
CREATE INDEX ix_review_actions_product ON product_review_actions (product_id, id DESC);
