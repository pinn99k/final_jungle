-- AI 진행자가 하려다 막힌 말 하나가 한 줄. 결정 #379, docs/erd.md 2장.
CREATE TABLE blocked_lines (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    broadcast_id BIGINT       NOT NULL REFERENCES broadcasts (id),
    -- 상품과 상관없는 말이면 비어 있다.
    product_id   BIGINT       REFERENCES products (id),
    text         VARCHAR(500) NOT NULL,
    stage        SMALLINT     NOT NULL,
    reason       VARCHAR(20)  NOT NULL,
    -- 어긋난 상품 정보의 이름. 상품 정보와 달라 막은 것에만 있다.
    fact         VARCHAR(100),
    created_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_blocked_lines_stage CHECK (stage BETWEEN 1 AND 3),
    CONSTRAINT ck_blocked_lines_reason
        CHECK (reason IN ('PROFANITY', 'MISMATCH', 'UNSUPPORTED', 'EXAGGERATION'))
);

CREATE INDEX ix_blocked_lines_broadcast ON blocked_lines (broadcast_id, id);
