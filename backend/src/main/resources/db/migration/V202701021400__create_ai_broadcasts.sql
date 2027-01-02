-- AI가 진행하는 방송(#322). 사람이 하는 방송에는 줄이 없다.
CREATE TABLE ai_broadcasts (
    broadcast_id BIGINT PRIMARY KEY REFERENCES broadcasts (id),
    company_id BIGINT NOT NULL REFERENCES members (id),
    -- 화면이 만든 요청 번호. 답을 못 받아 다시 보내도 방송이 둘이 되지 않는다.
    request_id UUID NOT NULL,
    -- 승인한 방송이 저절로 켜지는 때. broadcasts.scheduled_at에는 만든 때가 있어 쓰지 않는다.
    starts_at TIMESTAMPTZ NOT NULL,
    -- 상품 정보에 없어 기업에게 묻는 것과 그 답. AI가 아직 상품을 읽는 중이면 비어 있다.
    questions JSONB,
    -- 답을 보낸 때. 물을 것이 없으면 AI가 채운다.
    answered_at TIMESTAMPTZ,
    -- 분석과 이야기들. AI가 아직 쓰는 중이면 비어 있다.
    script JSONB,
    approved_at TIMESTAMPTZ,
    -- 지금 단계에서 AI가 잇따라 실패한 횟수. 다음 단계로 가면 0이다.
    failed_tries INT NOT NULL DEFAULT 0,
    -- AI가 할 일이 있으면 이때부터 한다. 하는 동안에는 뒤로 미뤄 두어 다른 서버가 같은 일을 하지 않고, 하다가 서버가 꺼지면 이때 다시 한다.
    next_try_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_ai_broadcasts_request UNIQUE (company_id, request_id),
    CONSTRAINT ck_ai_broadcasts_answered CHECK (answered_at IS NULL OR questions IS NOT NULL),
    CONSTRAINT ck_ai_broadcasts_script CHECK (script IS NULL OR answered_at IS NOT NULL),
    CONSTRAINT ck_ai_broadcasts_approved CHECK (approved_at IS NULL OR script IS NOT NULL)
);
