-- 운영자가 끝낸 방송마다 한 줄. 이유가 시청자에게 새지 않게, 모두가 읽는 broadcasts에 적지 않고 표를 나눈다.
CREATE TABLE broadcast_incidents (
    broadcast_id BIGINT       PRIMARY KEY REFERENCES broadcasts (id),
    operator_id  BIGINT       NOT NULL REFERENCES members (id),
    note         VARCHAR(200) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_broadcast_incidents_note CHECK (note <> '')
);
