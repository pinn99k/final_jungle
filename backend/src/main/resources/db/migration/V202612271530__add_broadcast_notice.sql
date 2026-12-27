-- 방송 채팅 맨 위에 붙는 공지(R-713). 새 공지가 앞의 것을 대신하므로 방송마다 하나만 남는다.
ALTER TABLE broadcasts
    ADD COLUMN notice    VARCHAR(100),
    ADD COLUMN notice_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_broadcasts_notice CHECK (
        (notice IS NULL AND notice_at IS NULL) OR (notice <> '' AND notice_at IS NOT NULL)
    );
