-- "국산 딸기"나 "방수"처럼 기업이 상품 정보에 적은 답으로 찾는다. 이 색인이 없으면 종류 없이 찾을 때 상품을 모두 읽는다.
CREATE INDEX IF NOT EXISTS ix_products_details ON products USING GIN (details jsonb_path_ops);
