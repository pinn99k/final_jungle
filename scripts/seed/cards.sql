-- companies.sql과 remove.sql이 함께 쓰는 시작 부분. 따로 돌리지 않는다. 내 컴퓨터의 DB인지 보고 기업 명단을 임시 표 cards에 읽는다.
-- 배포 서버의 DB(AWS RDS)는 터널로 이으면 주소가 localhost로 보인다. RDS에 늘 있는 역할 rdsadmin으로 한 번 더 본다.
SELECT NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'rdsadmin')
   AND (:'HOST' = '' OR :'HOST' LIKE '/%' OR :'HOST' IN ('localhost', '127.0.0.1', '::1')) AS here \gset
\if :here
\else
DO $$ BEGIN RAISE EXCEPTION '멈춤: 더미는 내 컴퓨터의 DB에만 넣고 지워요.'; END $$;
\endif
CREATE TEMP TABLE cards (
    no INT, name TEXT, email TEXT, domain TEXT, sells TEXT, made_in TEXT, phone TEXT, warranty TEXT,
    see_page TEXT, tone TEXT, price_level TEXT, model_prefix TEXT
) ON COMMIT DROP;
\copy cards FROM 'companies.csv' WITH (FORMAT csv, HEADER)
