-- 산 색과 크기를 살 때의 말로 남긴다. 나중에 기업이 옵션의 이름을 고쳐도 무엇을 샀는지 그대로 보인다(R-809).
-- 나누지 않고 파는 상품과, 이 칸이 생기기 전의 주문은 비어 있다.
ALTER TABLE order_items ADD COLUMN option_name VARCHAR(63);
