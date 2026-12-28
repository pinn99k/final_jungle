-- 채팅에는 닉네임만 보인다. 대소문자만 바꿔 남인 척하지 못하게 소문자로 견준다. 적은 그대로 보여 주려고 이메일과 달리 값은 바꾸지 않는다.
CREATE UNIQUE INDEX uq_members_nickname ON members (lower(nickname));
