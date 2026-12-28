-- "캠핑용품", "강아지 용품"은 '캠핑용', '강아지용'을 찾는 말이다. '여성용품'처럼 다른 물건을 뜻하는 것은 넣지 않는다.
INSERT INTO search_words (word, meaning, value, domain)
SELECT DISTINCT said.word, 'TAG', tag.value, tag.domain
FROM (VALUES
    ('캠핑용', '캠핑용품'),
    ('여행용', '여행용품'),
    ('등산용', '등산용품'),
    ('운동용', '운동용품'),
    ('사무용', '사무용품'),
    ('차량용', '차량용품'),
    ('차량용', '자동차용품'),
    ('강아지용', '강아지용품'),
    ('강아지용', '애견용품'),
    ('고양이용', '고양이용품')
) AS said (value, word)
JOIN search_words tag ON tag.word = said.value AND tag.meaning = 'TAG'
ON CONFLICT DO NOTHING;
