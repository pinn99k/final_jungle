-- "500원 이하", "10g 이하", "보라색"처럼 맞는 상품이 드문 문장은 상품을 모두 훑는다. 50만 개에서 0.7~1초가 0.02초 안쪽이 된다.
-- 식은 ProductSearchQuery.WEIGHT, VOLUME, Sizes.OF_OPTION과 같아야 쓰인다.
CREATE INDEX ix_products_price ON products (price);
CREATE INDEX ix_products_colors ON products USING gin (colors);
CREATE INDEX ix_products_weight ON products (((details->'weight'->>'g')::numeric));
CREATE INDEX ix_products_volume ON products ((COALESCE(details->'capacity'->>'ml', details->'weight'->>'ml')::numeric));
CREATE INDEX ix_product_options_size ON product_options ((regexp_replace(replace(lower(size), ' ', ''), '(mm|인치|사이즈|호)$', '')));
