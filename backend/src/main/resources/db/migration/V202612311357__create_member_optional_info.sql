-- 동의한 회원의 선택 정보. 줄이 있으면 동의한 것이고, 철회하면 줄을 지운다. docs/erd.md 2장.
CREATE TABLE member_optional_info (
    member_id       BIGINT      PRIMARY KEY REFERENCES members (id),
    -- 손님에게 보이는 카테고리 이름. 목록에 있는 이름인지는 서버가 확인한다.
    interests       TEXT[]      NOT NULL,
    birth_year      INTEGER,
    gender          VARCHAR(10),
    -- 어떤 문구를 보고 동의했는지.
    consent_version VARCHAR(20) NOT NULL,
    consented_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_member_optional_info_birth_year CHECK (birth_year >= 1900),
    CONSTRAINT ck_member_optional_info_gender CHECK (gender IN ('FEMALE', 'MALE'))
);
