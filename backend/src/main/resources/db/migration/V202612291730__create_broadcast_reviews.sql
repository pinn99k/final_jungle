-- 방송을 맡긴 기업의 평가(결정 #331). 기본키가 한 방송에 두 번 남기는 것을 막는다.
CREATE TABLE broadcast_reviews (
    broadcast_id BIGINT PRIMARY KEY REFERENCES broadcasts (id),
    stars SMALLINT NOT NULL,
    -- 적지 않았으면 비어 있다.
    message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_broadcast_reviews_stars CHECK (stars BETWEEN 1 AND 5)
);
