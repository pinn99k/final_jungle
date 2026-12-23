-- 로컬 전용 시연 방송. 방송이 하나도 없을 때만 넣는다. 쇼호스트는 X-Dev-Member-Id: 1 이다.
INSERT INTO broadcasts (title, category_code, host_id, status, created_at)
SELECT '히알루론 수분 앰플 라이브', 'COSMETICS', 1, 'SCHEDULED', now()
WHERE NOT EXISTS (SELECT 1 FROM broadcasts);
