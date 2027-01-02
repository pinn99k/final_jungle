CREATE TABLE showhost_profiles (
    member_id BIGINT PRIMARY KEY REFERENCES members (id),
    career VARCHAR(500),
    youtube_video_id VARCHAR(11),
    version BIGINT NOT NULL CHECK (version > 0),
    CHECK (youtube_video_id IS NULL OR youtube_video_id ~ '^[a-zA-Z0-9_-]{11}$')
);
