-- 한글 부분 검색(LIKE '%...%') 인덱스용 확장. 로컬에서만 저절로 켜지고 RDS에서는 직접 켠다 (ADR-0005)
CREATE EXTENSION IF NOT EXISTS pg_trgm;
