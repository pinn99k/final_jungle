-- 지어낸 기업 2,000곳(companies.csv)의 계정을 만든다. 상품은 올리지 않는다. 여러 번 돌려도 된다.
--
--   cd scripts/seed
--   psql "$DB_URL" -f companies.sql
--
-- 비밀번호는 여기에 적지 않고 시험 계정 포근상점(company@tcomuse.test)의 것을 그대로 쓴다. 그래서 백엔드를 먼저 한 번 켜 둬야 한다.
-- TEST_ACCOUNT_PASSWORD를 바꿨으면 백엔드를 다시 켠 뒤 이 파일도 다시 돌린다. 안 돌리면 앞의 비밀번호로 로그인된다.
--
-- 배포 서버(-v deployed=1)에서는 포근상점의 비밀번호를 쓰지 않는다. 상품을 올릴 사람만 아는 비밀번호의 BCrypt 해시를 -v password_hash='…'로 받는다.
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
BEGIN;
\ir cards.sql

\if :{?password_hash}
\else
\set password_hash ''
\endif
CREATE TEMP TABLE login ON COMMIT DROP AS
SELECT :'deployed' = 't' AS deployed, CASE WHEN :'deployed' = 't' THEN :'password_hash' ELSE password_hash END AS password_hash
FROM members
WHERE email = 'company@tcomuse.test' AND role = 'COMPANY';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM login) THEN
        RAISE EXCEPTION '포근상점 계정이 없어요. 백엔드를 한 번 켠 뒤 다시 돌려 주세요.';
    END IF;
    -- 따옴표 없이 적으면 셸이 해시의 $를 지운다. 모양이 틀린 해시를 넣으면 아무도 로그인하지 못한다.
    IF EXISTS (SELECT 1 FROM login WHERE deployed AND password_hash !~ '^\$2[aby]\$\d\d\$[./A-Za-z0-9]{53}$') THEN
        RAISE EXCEPTION '멈춤: 배포 서버에는 -v password_hash=''…''로 BCrypt 해시를 적어 주세요. 작은따옴표로 감싸요.';
    END IF;
END $$;

-- 같은 이름이나 이메일을 쓰는 회원이 이미 있으면 그 회원은 건드리지 않고 건너뛴다.
INSERT INTO members (email, password_hash, nickname, role, created_at)
SELECT c.email, login.password_hash, c.name, 'COMPANY', now()
FROM cards c, login
WHERE c.no > 1
ORDER BY c.no
ON CONFLICT DO NOTHING;

-- 비밀번호는 명단과 이메일, 이름이 모두 같은 기업만 맞춘다. 이메일만 같은 다른 회원의 비밀번호는 바꾸지 않는다.
UPDATE members m
SET password_hash = login.password_hash
FROM cards c, login
WHERE c.no > 1 AND m.email = c.email AND m.nickname = c.name AND m.role = 'COMPANY' AND m.password_hash <> login.password_hash;

SELECT count(*) AS "명단의 기업", count(m.id) AS "계정이 있는 기업",
       string_agg(c.name, ', ') FILTER (WHERE m.id IS NULL) AS "이름이나 이메일이 겹쳐 못 만든 기업"
FROM cards c LEFT JOIN members m ON m.email = c.email AND m.nickname = c.name AND m.role = 'COMPANY';
COMMIT;
