package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastClickController.Click;
import com.tcomuse.broadcast.BroadcastClickController.Type;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Repository;

/** R-1007. 손을 놓은 방향과 확대만, 같은 브라우저는 가장 최근 한 번만 기억한다. */
@Repository
class ModelReactions {
    private record Action(long productId, Type type) {}

    private record Visit(long broadcastId, Action action, UUID visitor) {}

    private final LinkedHashMap<Visit, Instant> recent = new LinkedHashMap<>();
    private final JdbcClient jdbc;

    ModelReactions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void add(long broadcastId, Click click) {
        boolean available =
                jdbc.sql(
                                """
                                SELECT EXISTS (
                                    SELECT 1 FROM broadcasts b
                                    JOIN broadcast_products bp ON bp.broadcast_id = b.id
                                    JOIN published_products p ON p.id = bp.product_id
                                    WHERE b.id = :broadcast AND b.ai_hosted AND b.status = 'LIVE'
                                      AND p.id = :product AND p.image_url LIKE '/api/products/images/%?model=1')
                                """)
                        .param("broadcast", broadcastId)
                        .param("product", click.productId())
                        .query(Boolean.class)
                        .single();
        if (!available) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "방송 중인 3D 상품이 없습니다.");
        }
        synchronized (this) {
            remember(broadcastId, click, Instant.now());
        }
    }

    synchronized void remember(long broadcastId, Click click, Instant now) {
        expire(now);
        Visit key =
                new Visit(
                        broadcastId,
                        new Action(click.productId(), click.type()),
                        click.visitorId());
        // 기존 누름 버퍼와 같은 한도로 제한한다. 꽉 차면 기존 반응의 만료만 갱신한다.
        if (recent.size() >= BroadcastClickBuffer.LIMIT && !recent.containsKey(key)) {
            throw new BusinessException(ErrorCode.CLICK_UNAVAILABLE);
        }
        recent.putLast(key, now);
    }

    @Scheduled(fixedDelay = 1000, scheduler = "clickScheduler")
    synchronized void clean() {
        expire(Instant.now());
    }

    private void expire(Instant now) {
        Instant since = now.minus(ReactionCount.WINDOW);
        while (!recent.isEmpty() && !recent.firstEntry().getValue().isAfter(since)) {
            recent.pollFirstEntry();
        }
    }

    synchronized List<ReactionCount> counts(long broadcastId, Instant now) {
        expire(now);
        Map<Action, Long> counts =
                recent.entrySet().stream()
                        .filter(e ->
                                e.getKey().broadcastId() == broadcastId
                                        && !e.getValue().isAfter(now))
                        .collect(
                                Collectors.groupingBy(
                                        e -> e.getKey().action(), Collectors.counting()));
        return counts.entrySet().stream()
                .filter(e -> e.getValue() >= ReactionCount.MIN_VISITORS)
                .map(e ->
                        new ReactionCount(
                                e.getKey().productId(), e.getKey().type().name(), e.getValue()))
                .toList();
    }
}
