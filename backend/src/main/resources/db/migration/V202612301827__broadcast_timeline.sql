-- 실제 키는 Secrets Manager에만 있다. 교체 뒤 지울 이름은 AWS가 삭제를 접수할 때까지 남긴다.
CREATE TABLE timeline_keys (
    id UUID PRIMARY KEY,
    active BOOLEAN NOT NULL,
    cleanup_after TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX timeline_one_key ON timeline_keys (active) WHERE active;

CREATE TABLE timeline_settings (
    broadcast_id BIGINT PRIMARY KEY REFERENCES broadcasts(id),
    enabled BOOLEAN NOT NULL,
    auto_switch BOOLEAN NOT NULL,
    revision UUID NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    next_run_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    spent BIGINT NOT NULL DEFAULT 0 CHECK (spent BETWEEN 0 AND 100000),
    stop_reason VARCHAR(12) CHECK (stop_reason IN ('LIMIT','FAILED')),
    CHECK (enabled OR NOT auto_switch),
    CHECK (NOT enabled OR stop_reason IS NULL)
);

CREATE TABLE timeline_daily_cost (
    day DATE PRIMARY KEY,
    spent BIGINT NOT NULL CHECK (spent BETWEEN 0 AND 500000)
);

CREATE TABLE timeline_lines (
    broadcast_id BIGINT NOT NULL REFERENCES broadcasts(id),
    line_id UUID NOT NULL,
    offset_ms BIGINT NOT NULL CHECK (offset_ms >= 0),
    masked_text VARCHAR(500) NOT NULL,
    revision UUID NOT NULL,
    processed BOOLEAN NOT NULL DEFAULT FALSE,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (broadcast_id,line_id)
);
CREATE INDEX timeline_window ON timeline_lines (broadcast_id, offset_ms);
CREATE INDEX timeline_pending ON timeline_lines (broadcast_id, offset_ms) WHERE NOT processed;
CREATE INDEX timeline_expiry ON timeline_lines (expires_at);

CREATE TABLE timeline_marks (
    broadcast_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    offset_ms BIGINT NOT NULL CHECK (offset_ms >= 0),
    topic VARCHAR(40) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (broadcast_id,product_id,offset_ms,topic),
    FOREIGN KEY (broadcast_id,product_id) REFERENCES broadcast_products(broadcast_id,product_id)
);
CREATE INDEX timeline_mark_expiry ON timeline_marks (expires_at);

CREATE TABLE timeline_access (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_id BIGINT NOT NULL REFERENCES members(id),
    broadcast_id BIGINT NOT NULL REFERENCES broadcasts(id),
    reason VARCHAR(20) NOT NULL CHECK (reason IN ('REPORT', 'DISPUTE', 'RECOVERY')),
    accessed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
