-- 더미 상품을 지운다. 요청 번호가 5eed로 시작하는 상품만 고르고 다른 상품은 건드리지 않는다.
-- 방송에 나왔거나 장바구니나 주문에 담긴 상품은 기록이 깨지므로 남기고 몇 개인지 알려 준다. 사진 파일은 지우지 않는다.
--
--   psql "$DB주소" -f remove.sql                  상품만 지우고 기업은 남긴다
--   psql "$DB주소" -v companies=1 -f remove.sql   기업 계정(seed-*@tcomuse.test)까지 지운다. 상품이나 방송이 남은 기업은 남긴다
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
BEGIN;
CREATE TEMP TABLE gone ON COMMIT DROP AS SELECT id FROM products WHERE request_id::text LIKE '5eed%';
CREATE INDEX ON gone (id);

-- 상품이나 옵션을 가리키는 표는 늘어날 수 있어 이름을 적지 않고 DB에 물어본다.
DO $$
DECLARE link record;
BEGIN
    FOR link IN
        SELECT c.conrelid::regclass AS source, a.attname AS source_column, c.confrelid = 'products'::regclass AS to_product
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
        WHERE c.contype = 'f'
          AND c.confrelid IN ('products'::regclass, 'product_options'::regclass)
          AND c.conrelid <> 'product_options'::regclass
    LOOP
        IF link.to_product THEN
            EXECUTE format('DELETE FROM gone WHERE id IN (SELECT %I FROM %s)', link.source_column, link.source);
        ELSE
            EXECUTE format(
                'DELETE FROM gone WHERE id IN (SELECT o.product_id FROM product_options o JOIN %s s ON s.%I = o.id)',
                link.source, link.source_column);
        END IF;
    END LOOP;
END $$;

DELETE FROM product_options WHERE product_id IN (SELECT id FROM gone);
DELETE FROM products WHERE id IN (SELECT id FROM gone);
SELECT (SELECT count(*) FROM gone) AS "지운 상품",
       (SELECT count(*) FROM products WHERE request_id::text LIKE '5eed%') AS "남긴 상품";

\if :{?companies}
CREATE TEMP TABLE gone_companies ON COMMIT DROP AS
SELECT id FROM members WHERE email LIKE 'seed-%@tcomuse.test' AND role = 'COMPANY';
CREATE INDEX ON gone_companies (id);
DO $$
DECLARE link record;
BEGIN
    FOR link IN
        SELECT c.conrelid::regclass AS source, a.attname AS source_column
        FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
        WHERE c.contype = 'f' AND c.confrelid = 'members'::regclass
    LOOP
        EXECUTE format('DELETE FROM gone_companies WHERE id IN (SELECT %I FROM %s)', link.source_column, link.source);
    END LOOP;
END $$;
DELETE FROM members WHERE id IN (SELECT id FROM gone_companies);
SELECT (SELECT count(*) FROM gone_companies) AS "지운 기업",
       (SELECT count(*) FROM members WHERE email LIKE 'seed-%@tcomuse.test' AND role = 'COMPANY') AS "남긴 기업";
\endif
COMMIT;
