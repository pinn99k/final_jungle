-- 욕설로 저절로 끝난 방송도 한 줄 남긴다. 끝낸 운영자와 이유 대신 걸린 말과 그 줄을 말하기 시작한 때를 적는다. 결정 #0000, docs/erd.md 2장.
ALTER TABLE broadcast_incidents
    ALTER COLUMN operator_id DROP NOT NULL,
    ALTER COLUMN note DROP NOT NULL,
    ADD COLUMN matched_word VARCHAR(50),
    ADD COLUMN spoken_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_broadcast_incidents_kind CHECK (
        (operator_id IS NOT NULL AND note IS NOT NULL AND matched_word IS NULL AND spoken_at IS NULL)
        OR (operator_id IS NULL AND note IS NULL AND matched_word IS NOT NULL AND spoken_at IS NOT NULL)),
    ADD CONSTRAINT ck_broadcast_incidents_word CHECK (matched_word <> '');
