-- 개인 문의와 방송 진행자가 기억하는 답에는 연결하지 않는다.
CREATE TABLE product_qas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products (id),
    question VARCHAR(200) NOT NULL CHECK (btrim(question) <> ''),
    answer VARCHAR(500) NOT NULL CHECK (btrim(answer) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    revision BIGINT NOT NULL DEFAULT 1 CHECK (revision > 0),
    UNIQUE (product_id, question)
);
