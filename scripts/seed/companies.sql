-- 지어낸 기업 2,000곳(companies.csv)의 계정을 만든다. 상품은 올리지 않는다. 여러 번 돌려도 된다.
--
--   cd scripts/seed
--   psql "$DB주소" -f companies.sql
--
-- 비밀번호는 여기에 적지 않고 시험 계정 포근상점(company@tcomuse.test)의 것을 그대로 쓴다. 그래서 백엔드를 먼저 한 번 켜 둬야 한다.
-- TEST_ACCOUNT_PASSWORD를 바꿨으면 백엔드를 다시 켠 뒤 이 파일도 다시 돌린다. 안 돌리면 앞의 비밀번호로 로그인된다.
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
BEGIN;
CREATE TEMP TABLE cards (
    no INT, name TEXT, email TEXT, domain TEXT, sells TEXT, made_in TEXT, phone TEXT, warranty TEXT,
    see_page TEXT, tone TEXT, price_level TEXT, model_prefix TEXT
) ON COMMIT DROP;
\copy cards FROM 'companies.csv' WITH (FORMAT csv, HEADER)

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM members WHERE email = 'company@tcomuse.test' AND role = 'COMPANY') THEN
        RAISE EXCEPTION '포근상점 계정이 없어요. 백엔드를 한 번 켠 뒤 다시 돌려 주세요.';
    END IF;
END $$;

-- 같은 이름이나 이메일을 쓰는 회원이 이미 있으면 그 회원은 건드리지 않고 건너뛴다.
INSERT INTO members (email, password_hash, nickname, role, created_at)
SELECT c.email, shop.password_hash, c.name, 'COMPANY', now()
FROM cards c, members shop
WHERE shop.email = 'company@tcomuse.test' AND c.no > 1
ORDER BY c.no
ON CONFLICT DO NOTHING;

UPDATE members m
SET password_hash = shop.password_hash
FROM members shop
WHERE shop.email = 'company@tcomuse.test' AND m.role = 'COMPANY'
  AND m.email LIKE 'seed-%@tcomuse.test' AND m.password_hash <> shop.password_hash;

SELECT count(*) AS "명단의 기업", count(m.id) AS "계정이 있는 기업",
       string_agg(c.name, ', ') FILTER (WHERE m.id IS NULL) AS "이름이나 이메일이 겹쳐 못 만든 기업"
FROM cards c LEFT JOIN members m ON m.email = c.email AND m.nickname = c.name AND m.role = 'COMPANY';
COMMIT;
