-- 욕설이 나와도 방송을 끝내지 않는다. 이 값으로 끝난 방송은 없다. 결정 #225.
ALTER TABLE broadcasts
    DROP CONSTRAINT ck_broadcasts_end_reason,
    ADD CONSTRAINT ck_broadcasts_end_reason
        CHECK (end_reason IN ('HOST', 'OPERATOR', 'TIME_LIMIT'));
