CREATE TABLE product_inquiries (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products (id),
    option_id BIGINT REFERENCES product_options (id),
    member_id BIGINT NOT NULL REFERENCES members (id),
    request_id UUID NOT NULL,
    is_public BOOLEAN NOT NULL DEFAULT FALSE,
    question VARCHAR(200) NOT NULL CHECK (btrim(question) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    answer VARCHAR(500) CHECK (btrim(answer) <> ''),
    answered_at TIMESTAMPTZ,
    UNIQUE (member_id, request_id),
    CHECK ((answer IS NULL) = (answered_at IS NULL))
);

CREATE INDEX ix_product_inquiries_product ON product_inquiries (product_id, id DESC);
CREATE INDEX ix_product_inquiries_member ON product_inquiries (member_id, id DESC);
CREATE INDEX ix_product_inquiries_pending ON product_inquiries (product_id, id) WHERE answer IS NULL;
CREATE INDEX ix_product_inquiries_answered ON product_inquiries (product_id, id DESC) WHERE answer IS NOT NULL;
