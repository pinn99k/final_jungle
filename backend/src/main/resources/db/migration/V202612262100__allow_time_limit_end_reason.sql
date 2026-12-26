-- 최대 방송 시간이 지나 저절로 끝난 방송(TIME_LIMIT)을 더한다.
ALTER TABLE broadcasts
    DROP CONSTRAINT ck_broadcasts_end_reason,
    ADD CONSTRAINT ck_broadcasts_end_reason
        CHECK (end_reason IN ('HOST', 'OPERATOR', 'PROFANITY', 'TIME_LIMIT'));
