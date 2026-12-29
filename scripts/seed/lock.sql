-- companies.sql로 만든 기업 계정으로 아무도 로그인하지 못하게 한다. 올린 상품은 그대로 보인다. 포근상점은 그대로 둔다.
-- 다시 열려면 companies.sql을 돌린다.
--
--   cd scripts/seed
--   psql "$DB_URL" -f lock.sql
\set ON_ERROR_STOP on
SET client_encoding = 'UTF8';
BEGIN;
\ir cards.sql

-- 비밀번호를 어떤 글자로도 만들어지지 않는 값으로 바꾼다.
UPDATE members m
SET password_hash = '!'
FROM cards c
WHERE c.no > 1 AND m.email = c.email AND m.nickname = c.name AND m.role = 'COMPANY';

SELECT count(*) AS "잠근 기업"
FROM cards c JOIN members m ON m.email = c.email AND m.nickname = c.name
WHERE c.no > 1 AND m.role = 'COMPANY' AND m.password_hash = '!';
COMMIT;
