-- 더미 상품을 지운다. 명단(companies.csv)에 있는 기업의 상품이고 요청 번호가 5eed□□□□-0000-4000-8000-으로 시작하는 것만 고른다.
-- 화면에서 등록한 상품의 요청 번호는 무작위라 앞의 네 글자는 우연히 같을 수 있어도 이 모양 전체가 같을 수는 없다.
-- 방송에 나왔거나 장바구니나 주문에 담긴 상품은 기록이 깨지므로 남기고 몇 개인지 알려 준다. 사진 파일은 지우지 않는다.
--
--   cd scripts/seed
--   psql "$DB_URL" -f remove.sql                  상품만 지우고 기업은 남긴다
--   psql "$DB_URL" -v companies=1 -f remove.sql   명단에서 만든 기업 계정까지 지운다. 포근상점, 그리고 상품이나 방송이 남은 기업은 남긴다
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
BEGIN;
\ir cards.sql
CREATE TEMP TABLE dummies ON COMMIT DROP AS
SELECT p.id
FROM products p JOIN members m ON m.id = p.company_id JOIN cards c ON c.email = m.email AND c.name = m.nickname
WHERE m.role = 'COMPANY' AND p.request_id::text ~ '^5eed[0-9a-f]{4}-0000-4000-8000-[0-9a-f]{12}$';
CREATE TEMP TABLE gone ON COMMIT DROP AS SELECT id FROM dummies;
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
       (SELECT count(*) FROM dummies JOIN products USING (id)) AS "남긴 상품";

-- companies가 정확히 1일 때만 기업을 지운다.
\if :{?companies}
\else
\set companies 0
\endif
SELECT :'companies' = '1' AS with_companies \gset
\if :with_companies
CREATE TEMP TABLE made ON COMMIT DROP AS
SELECT m.id FROM members m JOIN cards c ON c.email = m.email AND c.name = m.nickname WHERE c.no > 1 AND m.role = 'COMPANY';
CREATE TEMP TABLE gone_companies ON COMMIT DROP AS SELECT id FROM made;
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
       (SELECT count(*) FROM made JOIN members USING (id)) AS "남긴 기업";
\endif
COMMIT;
