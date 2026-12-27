-- 방송 좋아요. 한 줄이 '이 사람이 이 방송을 좋아한다'이고, 취소하면 지운다. 결정 #199, docs/erd.md 2장.
CREATE TABLE broadcast_likes (
    broadcast_id BIGINT      NOT NULL REFERENCES broadcasts (id),
    member_id    BIGINT      NOT NULL REFERENCES members (id),
    liked_at     TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (broadcast_id, member_id)
);
