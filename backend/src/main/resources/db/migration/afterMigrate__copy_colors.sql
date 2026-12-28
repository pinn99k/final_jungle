-- 색 하나만 적던 상품의 색을 새 칸으로 옮긴다. 번호가 있는 파일은 한 번만 돌아, 배포가 실패해 전의 서버로 되돌아간 사이에
-- 올라온 상품이 빠진다. 그래서 서버를 켤 때마다 도는 파일(Flyway의 afterMigrate)에 둔다. 옮길 것이 없으면 바로 끝난다.
-- 옵션의 색은 유니크 제약에 들어 있어, 고치는 동안 그 상품을 주문하지 못한다. 천 개씩 저장해 짧게 끊는다.
-- products.color를 지울 때 이 파일도 지운다.
DO $$
DECLARE
    batch BIGINT[];
    last BIGINT := 0;
BEGIN
    -- 시험처럼 앞의 번호까지만 옮기면 새 칸이 아직 없다.
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = current_schema() AND table_name = 'products' AND column_name = 'colors') THEN
        RETURN;
    END IF;
    LOOP
        SELECT array_agg(id), max(id) INTO batch, last
        FROM (SELECT id FROM products
              WHERE id > last AND color IS NOT NULL AND colors = '{}'
              ORDER BY id LIMIT 1000) AS next;
        EXIT WHEN batch IS NULL;

        UPDATE product_options o SET color = p.color
        FROM products p
        WHERE p.id = ANY (batch) AND o.product_id = p.id AND o.color IS NULL AND o.size IS NULL;

        UPDATE products SET colors = ARRAY[color] WHERE id = ANY (batch) AND colors = '{}';
        COMMIT;
    END LOOP;
END $$;
