-- 쓰임새 태그 다섯 개를 실제로 많이 쓰는 말로 바꾼다(docs/adr.md #228).
CREATE TEMPORARY TABLE renamed_tags (old_name TEXT PRIMARY KEY, new_name TEXT NOT NULL) ON COMMIT DROP;
INSERT INTO renamed_tags VALUES
    ('평소용', '데일리'),
    ('하객용', '하객룩'),
    ('부모님용', '부모님선물'),
    ('봄가을용', '간절기'),
    ('커플용', '커플');

-- 옛 이름도 말로는 남긴다. "평소용"이라고 찾거나 적어도 '데일리'로 읽는다.
UPDATE search_words
SET value = renamed_tags.new_name
FROM renamed_tags
WHERE search_words.meaning IN ('TAG', 'NOT_TAG') AND search_words.value = renamed_tags.old_name;

-- "부모님 선물"은 이제 한 낱말로 읽힌다. '선물용'도 함께 뜻해야 '선물용'만 단 상품이 계속 나온다.
INSERT INTO search_words (word, meaning, value)
VALUES ('부모님선물', 'TAG', '부모님선물'), ('부모님선물', 'TAG', '선물용')
ON CONFLICT DO NOTHING;

-- 옷이 아닌 상품에서 많이 쓰는데 사전에 없던 쓰임새
INSERT INTO search_words (word, meaning, value)
VALUES
    ('가정용', 'TAG', '가정용'), ('가정에서', 'TAG', '가정용'),
    ('업소용', 'TAG', '업소용'), ('식당용', 'TAG', '업소용'), ('상업용', 'TAG', '업소용'),
    ('영업용', 'TAG', '업소용'), ('매장용', 'TAG', '업소용')
ON CONFLICT DO NOTHING;

-- 이미 단 태그. 옛 이름과 새 이름을 둘 다 단 상품에는 하나만 남기고 순서는 그대로 둔다.
UPDATE products
SET tags = (
    SELECT array_agg(tag ORDER BY place)
    FROM (
        SELECT coalesce(renamed_tags.new_name, written.tag) AS tag, min(written.place) AS place
        FROM unnest(products.tags) WITH ORDINALITY AS written (tag, place)
        LEFT JOIN renamed_tags ON renamed_tags.old_name = written.tag
        GROUP BY 1
    ) AS renamed
)
WHERE tags && (SELECT array_agg(old_name) FROM renamed_tags);
