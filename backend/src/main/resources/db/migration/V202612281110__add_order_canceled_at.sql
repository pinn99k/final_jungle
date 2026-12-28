-- 주문을 취소한 때(R-819). 비어 있으면 취소하지 않은 주문이다. 취소한 주문도 지우지 않는다.
ALTER TABLE orders ADD COLUMN canceled_at TIMESTAMPTZ;
