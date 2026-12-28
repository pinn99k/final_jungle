-- 답을 못 받은 기업이 다시 눌러도 같은 상품이 두 개가 되지 않게 한다. 전에 올린 상품은 비어 있다.
ALTER TABLE products
    ADD COLUMN request_id UUID,
    ADD CONSTRAINT uq_products_request UNIQUE (company_id, request_id);
