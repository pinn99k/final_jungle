ALTER TABLE product_inquiries
    ADD COLUMN source VARCHAR(12) NOT NULL DEFAULT 'PRODUCT',
    ADD COLUMN broadcast_id BIGINT,
    ADD COLUMN chat_id BIGINT UNIQUE REFERENCES chat_messages(id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_inquiry_live_item FOREIGN KEY (broadcast_id, product_id)
        REFERENCES broadcast_products(broadcast_id, product_id),
    -- 채팅 보관 기간이 끝나도 공개 상품 게시판에 질문이 섞이지 않게 출처를 보존한다.
    ADD CONSTRAINT ck_inquiry_source CHECK (
        (source = 'PRODUCT' AND broadcast_id IS NULL AND chat_id IS NULL)
        OR (source = 'LIVE_AI' AND broadcast_id IS NOT NULL AND chat_id IS NULL AND is_public)
        OR (source = 'LIVE_CHAT' AND broadcast_id IS NOT NULL AND option_id IS NULL AND is_public)
    );

CREATE INDEX ix_inquiry_broadcast ON product_inquiries (broadcast_id, id)
    WHERE broadcast_id IS NOT NULL;
CREATE INDEX ix_inquiry_board ON product_inquiries (product_id, id DESC)
    WHERE source = 'PRODUCT';
