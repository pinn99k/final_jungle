-- 약관 동의(R-022)와 회원 탈퇴(R-021). docs/erd.md 2장, 결정 docs/adr.md #435.
-- 이미 있는 회원과 미리 만든 계정은 동의한 기록이 없어 비워 둔다.
ALTER TABLE members ADD COLUMN terms_version VARCHAR(20);
ALTER TABLE members ADD COLUMN terms_agreed_at TIMESTAMPTZ;
ALTER TABLE members ADD COLUMN withdrawn_at TIMESTAMPTZ;

-- 탈퇴해도 주문이 가리키는 회원 줄은 남기고 이메일과 닉네임만 비운다.
ALTER TABLE members ALTER COLUMN email DROP NOT NULL;
ALTER TABLE members ALTER COLUMN nickname DROP NOT NULL;

-- CHECK는 NULL인 결과를 통과시키므로 IS NULL과 IS NOT NULL로만 적는다.
ALTER TABLE members ADD CONSTRAINT ck_members_withdrawn CHECK (
    (withdrawn_at IS NULL AND email IS NOT NULL AND nickname IS NOT NULL)
    OR (withdrawn_at IS NOT NULL AND email IS NULL AND nickname IS NULL));
ALTER TABLE members ADD CONSTRAINT ck_members_terms
    CHECK ((terms_version IS NULL) = (terms_agreed_at IS NULL));
