-- 모집 글에 한 지원(결정 #309). 기본키가 한 사람이 같은 글에 두 번 지원하는 것을 막는다.
CREATE TABLE recruitment_applications (
    recruitment_id BIGINT NOT NULL REFERENCES recruitments (id),
    showhost_id BIGINT NOT NULL REFERENCES members (id),
    -- 적지 않았으면 비어 있다.
    message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (recruitment_id, showhost_id)
);

-- 쇼호스트가 자기가 지원한 글을 볼 때 쓴다.
CREATE INDEX ix_recruitment_applications_showhost ON recruitment_applications (showhost_id);
