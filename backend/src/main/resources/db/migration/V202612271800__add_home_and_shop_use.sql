-- 옷이 아닌 상품에서 많이 쓰는 쓰임새 두 개를 검색 사전에 더한다(docs/adr.md #228).
-- 상품 이름에 적힌 말도 태그처럼 보게 된 뒤에(#235) 넣는다. 먼저 넣으면 태그 없이 이름만 "가정용 믹서기"인 상품이 밀린다.
INSERT INTO search_words (word, meaning, value)
VALUES
    ('가정용', 'TAG', '가정용'),
    ('업소용', 'TAG', '업소용'),
    ('식당용', 'TAG', '업소용'),
    ('상업용', 'TAG', '업소용'),
    ('영업용', 'TAG', '업소용'),
    ('매장용', 'TAG', '업소용')
ON CONFLICT DO NOTHING;
