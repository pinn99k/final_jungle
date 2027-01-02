-- 가입 없이 써 보는 임시 계정(R-008). docs/erd.md 2장, 결정 docs/adr.md #485.
-- 비어 있으면 보통 회원이다.
ALTER TABLE members ADD COLUMN expires_at TIMESTAMPTZ;

-- 임시 계정은 이메일이 없고 닉네임만 있다. CHECK는 NULL인 결과를 통과시키므로 IS NULL과 IS NOT NULL로만 적는다.
ALTER TABLE members DROP CONSTRAINT ck_members_withdrawn;
ALTER TABLE members ADD CONSTRAINT ck_members_withdrawn CHECK (
    (withdrawn_at IS NULL AND nickname IS NOT NULL
        AND ((expires_at IS NULL AND email IS NOT NULL)
            OR (expires_at IS NOT NULL AND email IS NULL)))
    OR (withdrawn_at IS NOT NULL AND email IS NULL AND nickname IS NULL));
ALTER TABLE members ADD CONSTRAINT ck_members_guest
    CHECK (expires_at IS NULL OR (role = 'BUYER' AND terms_version IS NOT NULL));

-- 시간이 지난 것을 찾는다. 이미 지운 것은 넣지 않는다.
CREATE INDEX ix_members_guest_expires ON members (expires_at)
    WHERE expires_at IS NOT NULL AND withdrawn_at IS NULL;
