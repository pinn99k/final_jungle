-- 기존 주제는 모두 자동으로 생성했다. 주제와 공개 응답의 이름은 바꾸지 않는다.
ALTER TABLE timeline_marks ADD COLUMN manual BOOLEAN NOT NULL DEFAULT FALSE;

-- 방송마다 검증을 마친 마지막 구간만 보관한다. 상품 사건은 기존 이력에만 기록한다.
ALTER TABLE timeline_settings
    ADD COLUMN last_from_ms BIGINT,
    ADD COLUMN last_offset_ms BIGINT,
    ADD COLUMN last_product_id BIGINT,
    ADD COLUMN last_topics TEXT[] NOT NULL DEFAULT '{}',
    ADD COLUMN last_action VARCHAR(8) CHECK (last_action IN ('START','SWITCH','END','NONE','LATE')),
    ADD COLUMN last_event_id BIGINT,
    ADD COLUMN last_since_ms BIGINT,
    ADD COLUMN last_expires_at TIMESTAMPTZ,
    ADD FOREIGN KEY (broadcast_id, last_product_id) REFERENCES broadcast_products(broadcast_id, product_id),
    ADD CONSTRAINT timeline_last_complete CHECK (
        (last_expires_at IS NULL AND last_from_ms IS NULL AND last_offset_ms IS NULL
            AND last_action IS NULL AND last_event_id IS NULL AND last_since_ms IS NULL
            AND last_product_id IS NULL AND cardinality(last_topics) = 0)
        OR (last_expires_at IS NOT NULL AND last_from_ms IS NOT NULL AND last_offset_ms IS NOT NULL
            AND last_action IS NOT NULL AND last_event_id IS NOT NULL AND last_since_ms IS NOT NULL
            AND last_from_ms >= 0 AND last_offset_ms >= last_from_ms
            AND last_event_id >= 0 AND last_since_ms >= 0)
    );

CREATE INDEX timeline_last_expiry ON timeline_settings (last_expires_at)
    WHERE last_expires_at IS NOT NULL;
