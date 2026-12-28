-- 답을 못 받은 기업이 다시 눌러도 같은 상품이 두 개가 되지 않게 한다. 전에 올린 상품은 비어 있다.
-- 리뷰하는 동안 request_id를 먼저 더한 개발 DB가 있어 IF NOT EXISTS를 붙인다.
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS request_id  UUID,
    -- 사진의 내용과 순서로 만든 값. 사진만 바꿔 다시 보냈는지 견준다.
    ADD COLUMN IF NOT EXISTS photos_hash TEXT;
