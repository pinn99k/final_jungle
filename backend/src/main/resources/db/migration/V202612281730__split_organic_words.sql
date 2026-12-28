-- '무농약'과 '친환경'을 단 쌀이 "유기농 쌀이에요."라고 보였다. 셋은 인증이 따로여서 뜻이 같은 말로 두지 않는다.
UPDATE search_words SET value = word WHERE meaning = 'TAG' AND value = '유기농' AND word IN ('무농약', '친환경');
