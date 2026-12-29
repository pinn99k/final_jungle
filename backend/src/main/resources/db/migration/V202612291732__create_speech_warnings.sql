-- 쇼호스트가 한 위험한 말 하나가 한 줄. 풀리지 않은 줄이 있으면 그 방송의 소리가 꺼져 있다. 결정 #225, docs/erd.md 2장.
CREATE TABLE speech_warnings (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    broadcast_id BIGINT       NOT NULL REFERENCES broadcasts (id),
    kind         VARCHAR(20)  NOT NULL,
    word         VARCHAR(100) NOT NULL,
    spoken_at    TIMESTAMPTZ  NOT NULL,
    released_at  TIMESTAMPTZ,
    released_by  VARCHAR(20),
    CONSTRAINT ck_speech_warnings_kind CHECK (kind IN ('PROFANITY')),
    CONSTRAINT ck_speech_warnings_word CHECK (word <> ''),
    CONSTRAINT ck_speech_warnings_released_by
        CHECK (released_by IN ('CORRECTED', 'HOST', 'LOST', 'ENDED')),
    CONSTRAINT ck_speech_warnings_released CHECK ((released_at IS NULL) = (released_by IS NULL))
);

CREATE INDEX ix_speech_warnings_broadcast ON speech_warnings (broadcast_id);
-- 같은 말을 되풀이해도 풀리기 전에는 하나다.
CREATE UNIQUE INDEX ux_speech_warnings_open
    ON speech_warnings (broadcast_id, kind, word) WHERE released_at IS NULL;
