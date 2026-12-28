-- 칸을 더하는 파일과 나눈다. 한 파일이면 색을 옮기는 동안 표가 통째로 잠겨 상품을 읽지도 못한다.
UPDATE products SET colors = ARRAY[color] WHERE color IS NOT NULL AND colors = '{}';

UPDATE product_options o SET color = p.color
FROM products p
WHERE p.id = o.product_id AND p.color IS NOT NULL AND o.color IS NULL AND o.size IS NULL;
