-- 이전 공개 목차는 판매 이력에서 소개 시각을 가져왔다. 아직 기한이 남은 기존 소개만 한 번 옮긴다.
INSERT INTO timeline_marks(broadcast_id,product_id,offset_ms,topic,expires_at,manual)
SELECT broadcast_id,product_id,offset_ms,'상품 소개',occurred_at+interval '7 days',true
FROM (
    SELECT broadcast_id,product_id,offset_ms,occurred_at,
           lead(offset_ms) OVER (PARTITION BY broadcast_id ORDER BY id) AS ended_ms
    FROM broadcast_events
    WHERE type='PRODUCT_CHANGED' AND occurred_at > now()-interval '7 days'
) previous
WHERE product_id IS NOT NULL AND (ended_ms IS NULL OR ended_ms>offset_ms)
ON CONFLICT DO NOTHING;

-- 이전 앱이 켠 분석은 유지하되, 자동 전환 설정과 진행 중이던 전환 요청은 무효로 한다.
UPDATE timeline_settings SET auto_switch=false,revision=gen_random_uuid(),changed_at=clock_timestamp()
WHERE auto_switch;
