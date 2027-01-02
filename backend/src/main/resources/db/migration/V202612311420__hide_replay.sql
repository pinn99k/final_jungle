-- 공개 기간은 종료 시각을 기준으로 한다. 비공개를 해제해도 보관 기간이 늘어나지 않는다.
ALTER TABLE broadcasts
    ADD COLUMN replay_hidden_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_broadcasts_replay_hidden
        CHECK (replay_hidden_at IS NULL OR
               (status = 'ENDED' AND end_reason IN ('HOST', 'TIME_LIMIT') AND replay_deleted_at IS NULL));

-- 종료 시각과 방송 번호를 함께 정렬해 다음 20건부터 읽는다.
CREATE INDEX ix_broadcasts_ended_at ON broadcasts (ended_at DESC, id DESC) WHERE status = 'ENDED';
