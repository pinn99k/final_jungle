-- 이 브랜치에만 있다. 핑구 컴퓨터의 DB는 앞 모양(V202612281400)을 이미 적용해, 새 모양(V202612281600)이 더할 칸을 비켜 둔다.
ALTER TABLE products RENAME COLUMN colors TO colors_before;
ALTER TABLE products ADD COLUMN color VARCHAR(10);
