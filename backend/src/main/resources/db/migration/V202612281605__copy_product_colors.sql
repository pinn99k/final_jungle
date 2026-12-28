-- 이 브랜치에만 있다. V202612281555가 비켜 둔 색을 옮긴다.
UPDATE products SET colors = colors_before;
ALTER TABLE products DROP COLUMN colors_before;
