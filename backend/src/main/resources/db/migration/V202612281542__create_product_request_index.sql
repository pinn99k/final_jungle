-- 칸을 더하는 파일과 나눈다. 한 파일이면 색인을 만드는 동안 표가 통째로 잠겨 상품을 읽지도 못한다.
-- 번호가 있는 상품만 담는다. 이미 있는 상품에는 번호가 없어 금방 만들고, 그동안 상품을 고치는 요청만 기다린다.
-- CONCURRENTLY는 쓰지 않는다. Flyway가 따로 열어 둔 트랜잭션이 끝나기를 기다리느라 서버가 켜지지 않는다.
CREATE UNIQUE INDEX IF NOT EXISTS uq_products_request
    ON products (company_id, request_id) WHERE request_id IS NOT NULL;
