-- 욕설이라 올리지 않은 채팅이 있었다는 사실만 남긴다. 글은 남기지 않는다. 결정 #171, docs/erd.md 2장.
ALTER TABLE broadcast_events
    DROP CONSTRAINT ck_broadcast_events_type,
    ADD CONSTRAINT ck_broadcast_events_type
        CHECK (type IN ('STARTED', 'ENTERED', 'PRODUCT_CHANGED', 'CHAT_BLOCKED', 'ENDED')),
    ADD CONSTRAINT ck_broadcast_events_chat_blocked
        CHECK (type <> 'CHAT_BLOCKED' OR member_id IS NOT NULL);
