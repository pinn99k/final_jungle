-- 방송마다 영상 통로(IVS 채널) 하나. 송출 키는 비밀값이라 적지 않고 필요할 때 IVS에서 읽는다.
CREATE TABLE broadcast_videos (
    broadcast_id    BIGINT       PRIMARY KEY REFERENCES broadcasts (id),
    channel_arn     VARCHAR(200) NOT NULL UNIQUE,
    stream_key_arn  VARCHAR(200) NOT NULL,
    ingest_endpoint VARCHAR(200) NOT NULL,
    playback_url    VARCHAR(500) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    closed_at       TIMESTAMPTZ
);

-- 끝난 방송의 통로를 5초마다 찾는다. 지운 것은 빼서 표가 커져도 빠르다.
CREATE INDEX ix_broadcast_videos_open ON broadcast_videos (broadcast_id) WHERE closed_at IS NULL;
