-- 옷이 아닌 상품에서 많이 쓰는 쓰임새 두 개를 검색 사전에 더한다(docs/adr.md #228).
-- 상품 이름에 적힌 말도 태그처럼 보게 된 뒤에(#235) 넣는다. 먼저 넣으면 태그 없이 이름만 "가정용 믹서기"인 상품이 밀린다.

INSERT INTO search_words (word, meaning, value)
VALUES
    ('가정용', 'TAG', '가정용'),
    ('업소용', 'TAG', '업소용')
ON CONFLICT DO NOTHING;

-- 같은 뜻으로 읽을 말. 여러 기업이 써서 이미 사전에 올라간 말은 옮기고, 꺼 둔 말은 끈 채로 옮긴다.
-- 옛 줄을 남겨 두면 "식당용"이 '식당용'과 '업소용' 두 태그로 읽힌다.
INSERT INTO search_words (word, meaning, value, enabled)
SELECT same.word, 'TAG', '업소용', coalesce(learned.enabled, TRUE)
FROM unnest(ARRAY['식당용', '상업용', '영업용', '매장용']) AS same (word)
LEFT JOIN search_words learned
    ON learned.word = same.word AND learned.meaning = 'TAG' AND learned.value = same.word
ON CONFLICT DO NOTHING;

DELETE FROM search_words
WHERE meaning = 'TAG' AND value = word AND word IN ('식당용', '상업용', '영업용', '매장용');

-- 기업이 이미 단 태그도 맞춘다. 그대로 두면 "식당용 냉장고"로 찾아도 '식당용'을 단 상품이 맞지 않는다.
UPDATE products
SET tags = (
    SELECT array_agg(tag ORDER BY place)
    FROM (
        SELECT CASE WHEN written.tag IN ('식당용', '상업용', '영업용', '매장용') THEN '업소용' ELSE written.tag END AS tag,
               min(written.place) AS place
        FROM unnest(products.tags) WITH ORDINALITY AS written (tag, place)
        GROUP BY 1
    ) AS renamed
)
WHERE tags && ARRAY['식당용', '상업용', '영업용', '매장용'];
