-- 미리 보기 DB에만 넣는다. 방송 넷에 시험 영상의 주소를 붙인다. 두 번 돌려도 같다.
INSERT INTO broadcast_videos (broadcast_id, channel_arn, stream_key_arn, ingest_endpoint, playback_url, created_at)
SELECT b.id, 'test-live-' || b.id, 'test-live-' || b.id, 'test', '/test-live/' || t.n || '.m3u8', now()
FROM (VALUES (1, '롱패딩이랑 코트, 입어 보고 비교해요'), (2, '거실 분위기 바꾸는 소파와 러그'),
             (3, '겨울 니트, 두께별로 만져 봐요'), (4, '집들이 선물, 뭐가 좋을까요')) AS t (n, title)
JOIN broadcasts b ON b.title = t.title AND b.status = 'LIVE'
ON CONFLICT (broadcast_id) DO UPDATE SET playback_url = excluded.playback_url, closed_at = NULL;
