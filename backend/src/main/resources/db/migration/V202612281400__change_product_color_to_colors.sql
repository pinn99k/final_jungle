-- 색마다 재고를 따로 두면 한 상품에 색이 여럿이다(R-809). 파는 색은 옵션에 적힌 것이 맞고, 여기에는 손님이 찾을 때 읽는 색을 모아 둔다.
UPDATE product_options o SET color = p.color
FROM products p
WHERE p.id = o.product_id AND p.color IS NOT NULL AND o.color IS NULL AND o.size IS NULL;

ALTER TABLE products ALTER COLUMN color TYPE TEXT[] USING array_remove(ARRAY[color::text], NULL);
ALTER TABLE products ALTER COLUMN color SET DEFAULT '{}';
ALTER TABLE products ALTER COLUMN color SET NOT NULL;
ALTER TABLE products RENAME COLUMN color TO colors;
