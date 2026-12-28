-- 색마다 재고를 따로 두면 한 상품에 색이 여럿이다(R-809). 파는 색은 옵션에 적힌 것이 맞고, 여기에는 손님이 찾을 때 읽는 색을 모아 둔다.
-- 배포가 실패하면 전의 서버로 저절로 되돌아간다. 전의 서버가 읽는 color는 남겨 두고, 이 배포가 자리 잡은 뒤 다른 파일로 지운다.
-- 리뷰하는 동안 이 칸을 먼저 더한 개발 DB가 있어 IF NOT EXISTS를 붙인다.
ALTER TABLE products ADD COLUMN IF NOT EXISTS colors TEXT[] NOT NULL DEFAULT '{}';
