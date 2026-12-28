-- 종류마다 다른 정보, 설명 글, 더 보여 줄 사진. 무엇을 묻는지는 product/questions.yml에 있다.
ALTER TABLE products
    -- 질문의 이름과 답. 숫자는 {"weight": {"value": 720, "unit": "g"}}처럼 단위를 나눠 담는다.
    ADD COLUMN details          JSONB  NOT NULL DEFAULT '{}',
    ADD COLUMN description      TEXT,
    -- 대표 사진(image_url) 다음에 보일 순서대로다.
    ADD COLUMN extra_image_urls TEXT[] NOT NULL DEFAULT '{}';
