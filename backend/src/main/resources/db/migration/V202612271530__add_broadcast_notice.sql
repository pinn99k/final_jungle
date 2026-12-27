-- 방송 채팅 맨 위에 붙는 공지(R-713). 새 공지가 앞의 것을 대신하므로 방송마다 하나만 남는다.
ALTER TABLE broadcasts
    ADD COLUMN notice    VARCHAR(100),
    ADD COLUMN notice_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_broadcasts_notice CHECK (
        -- 빈 값과 견준 결과는 거짓이 아니라 '모름'이고 CHECK는 '모름'을 통과시킨다. 그래서 IS NOT NULL을 따로 적는다.
        (notice IS NULL AND notice_at IS NULL)
        OR (notice IS NOT NULL AND btrim(notice) <> '' AND notice_at IS NOT NULL)
    );
