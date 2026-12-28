-- 쓰임새 태그 다섯 개를 실제로 많이 쓰는 말로 바꾼다(docs/adr.md #228).
CREATE TEMPORARY TABLE renamed_tags (old_name TEXT PRIMARY KEY, new_name TEXT NOT NULL) ON COMMIT DROP;
INSERT INTO renamed_tags VALUES
    ('평소용', '데일리'),
    ('하객용', '하객룩'),
    ('부모님용', '부모님선물'),
    ('봄가을용', '간절기'),
    ('커플용', '커플');

-- 같은 말이 새 이름으로도 이미 있으면 옛 줄은 지운다. 둘 다 두면 아래에서 똑같은 줄이 되어 멈춘다.
DELETE FROM search_words old
USING renamed_tags, search_words renamed
WHERE old.value = renamed_tags.old_name AND renamed.value = renamed_tags.new_name
  AND (old.word, old.meaning, old.domain) IS NOT DISTINCT FROM (renamed.word, renamed.meaning, renamed.domain)
  AND old.meaning IN ('TAG', 'NOT_TAG');

-- 옛 이름도 말로는 남긴다. "평소용"이라고 찾거나 적어도 '데일리'로 읽는다.
UPDATE search_words
SET value = renamed_tags.new_name
FROM renamed_tags
WHERE search_words.meaning IN ('TAG', 'NOT_TAG') AND search_words.value = renamed_tags.old_name;

-- '부모님선물'은 사전에 꺼 둔다. 한 낱말로 읽으면 "부모님 선물세트"의 "세트"가 모르는 글자로 남아 통째로 버려진다.
-- 꺼 두면 "부모님"과 "선물세트"로 따로 읽고, 여러 기업이 이 태그를 써도 다시 올라가지 않는다.
INSERT INTO search_words (word, meaning, value, enabled)
VALUES ('부모님선물', 'TAG', '부모님선물', FALSE)
ON CONFLICT ON CONSTRAINT uq_search_words DO UPDATE SET enabled = FALSE;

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
