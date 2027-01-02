-- 시험 방송(R-1005). 승인하지 않은 대본으로 켜므로 손님이 보는 목록, 검색, 리포트에서 모두 뺀다.
ALTER TABLE broadcasts ADD COLUMN trial BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE ai_trials (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- 켜기 전에 끝난 시험은 방송을 지우고 까닭만 남긴다.
    broadcast_id BIGINT UNIQUE REFERENCES broadcasts (id) ON DELETE SET NULL,
    starter_id BIGINT NOT NULL REFERENCES members (id),
    created_at TIMESTAMPTZ NOT NULL,
    -- 첫 말의 소리가 손님 화면에서 나기 시작한 때. 5분은 여기부터 센다.
    first_sound_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    end_reason TEXT CHECK (end_reason IN ('DONE', 'STOPPED', 'SCRIPT', 'HOST', 'MONEY', 'LATE')),
    CONSTRAINT ck_ai_trials_ended CHECK ((ended_at IS NULL) = (end_reason IS NULL))
);

-- 돈이 나가는 시험이 둘 겹치지 않게, 끝나지 않은 줄은 하나만 둔다.
CREATE UNIQUE INDEX uq_ai_trials_open ON ai_trials ((TRUE)) WHERE ended_at IS NULL;
CREATE INDEX ix_ai_trials_starter ON ai_trials (starter_id, id DESC);
