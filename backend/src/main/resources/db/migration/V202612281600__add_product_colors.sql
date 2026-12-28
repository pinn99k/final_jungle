-- 색마다 재고를 따로 두면 한 상품에 색이 여럿이다(R-809). 파는 색은 옵션에 적힌 것이 맞고, 여기에는 손님이 찾을 때 읽는 색을 모아 둔다.
-- 배포가 실패하면 전의 서버로 저절로 되돌아간다. 전의 서버가 읽는 color는 남겨 두고, 이 배포가 자리 잡은 뒤 다른 파일로 지운다.
ALTER TABLE products ADD COLUMN colors TEXT[] NOT NULL DEFAULT '{}';
UPDATE products SET colors = ARRAY[color] WHERE color IS NOT NULL;

UPDATE product_options o SET color = p.color
FROM products p
WHERE p.id = o.product_id AND p.color IS NOT NULL AND o.color IS NULL AND o.size IS NULL;
