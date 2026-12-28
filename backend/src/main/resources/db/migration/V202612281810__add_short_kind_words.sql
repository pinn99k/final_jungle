-- "숏 부츠"의 숏을 알아듣게 한다. 숏패딩과 숏코트만 사전에 있었다.
INSERT INTO search_words (word, meaning, kind_id, value, domain)
SELECT said.word, 'KIND', k.id, said.value, k.domain
FROM (VALUES
    ('부츠', '앵클부츠', '숏부츠'),
    ('부츠', '앵클부츠', '짧은부츠'),
    ('치마', '미니스커트', '숏스커트'),
    ('치마', '미니스커트', '숏치마'),
    ('원피스', '미니원피스', '숏원피스')
) AS said (kind, value, word)
JOIN product_kinds k ON k.name = said.kind
ON CONFLICT DO NOTHING;
