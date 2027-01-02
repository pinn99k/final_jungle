CREATE TABLE order_inquiries (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES orders(id),
    company_id BIGINT NOT NULL REFERENCES members(id),
    answered_at TIMESTAMPTZ
);
CREATE INDEX ix_order_inquiries_company ON order_inquiries(company_id, order_id, id DESC);
CREATE INDEX ix_order_inquiries_order ON order_inquiries(order_id);

CREATE TABLE order_inquiry_messages (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    inquiry_id BIGINT NOT NULL REFERENCES order_inquiries(id) ON DELETE CASCADE,
    author VARCHAR(7) NOT NULL CHECK (author IN ('BUYER', 'COMPANY')),
    body VARCHAR(1000) NOT NULL CHECK (btrim(body) <> ''),
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_order_inquiry_messages_inquiry ON order_inquiry_messages(inquiry_id, id DESC);
