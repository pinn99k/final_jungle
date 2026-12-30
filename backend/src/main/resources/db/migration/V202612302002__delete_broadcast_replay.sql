ALTER TABLE broadcasts
    ADD COLUMN replay_deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_broadcasts_replay_deleted
        CHECK (replay_deleted_at IS NULL OR
               (status = 'ENDED' AND end_reason IN ('HOST', 'TIME_LIMIT')));
