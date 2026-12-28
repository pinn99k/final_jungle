-- 기업이 흔히 적는데 색으로 읽지 못하던 이름. "민트"와 "레몬"은 맛이나 과일이기도 해서 손님의 문장에서는 "색"을 붙였을 때만 색이다.
INSERT INTO search_words (word, meaning, value)
VALUES
    ('오트밀색', 'COLOR', '베이지색'),
    ('소라색', 'COLOR', '파란색'),
    ('연청', 'COLOR', '파란색'),
    ('중청', 'COLOR', '파란색'),
    ('진청', 'COLOR', '파란색'),
    ('흑청', 'COLOR', '검은색'),
    ('먹색', 'COLOR', '검은색'),
    ('코코아색', 'COLOR', '갈색'),
    ('모카색', 'COLOR', '갈색'),
    ('민트색', 'COLOR', '초록색'),
    ('레몬색', 'COLOR', '노란색'),
    ('미드나이트색', 'COLOR', '남색'),
    ('네이비블루', 'COLOR', '남색')
ON CONFLICT DO NOTHING;
