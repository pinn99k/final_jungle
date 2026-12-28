-- "캠핑용품", "강아지 용품"은 '캠핑용', '강아지용'을 찾는 말이다. '여성용품'처럼 다른 물건을 뜻하는 것은 넣지 않는다.
-- "대학생 노트북"의 대학생은 '학생용'을 찾는 말이다.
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
    ('고양이용', '고양이용품'),
    ('학생용', '초등학생'),
    ('학생용', '중학생'),
    ('학생용', '고등학생'),
    ('학생용', '대학생')
) AS said (value, word)
JOIN search_words tag ON tag.word = said.value AND tag.meaning = 'TAG'
ON CONFLICT DO NOTHING;

-- "롱 다운재킷"에 숏패딩을 주지 않는다.
INSERT INTO search_words (word, meaning, kind_id, value, domain)
SELECT said.word, 'KIND', k.id, said.value, k.domain
FROM (VALUES
    ('롱패딩', '롱다운재킷'),
    ('롱패딩', '긴다운재킷'),
    ('롱패딩', '롱다운'),
    ('숏패딩', '숏다운재킷'),
    ('숏패딩', '짧은다운재킷'),
    ('숏패딩', '숏다운')
) AS said (value, word)
JOIN product_kinds k ON k.name = '패딩'
ON CONFLICT DO NOTHING;
