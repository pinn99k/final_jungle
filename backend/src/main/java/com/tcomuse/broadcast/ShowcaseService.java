package com.tcomuse.broadcast;

import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class ShowcaseService {
    record Show(
            long id,
            String title,
            Long companyId,
            String companyNickname,
            Long hostId,
            String hostNickname,
            Instant startedAt,
            Instant endedAt,
            String imageUrl,
            int productCount) {}

    record Product(
            long id,
            String name,
            String imageUrl,
            int price,
            String companyNickname,
            boolean soldOut) {}

    record Profile(
            String nickname,
            Role role,
            List<Show> broadcasts,
            List<Product> products,
            Long nextBefore) {}

    private record Person(String nickname, Role role) {}

    private static final int PAGE_SIZE = 30;
    // ReplayManagement와 같은 공개 기간을 적용한다. 녹화 조각은 시청자가 방송을 열 때만 확인한다.
    private static final String REPLAY =
            """
            (:recording AND b.status = 'ENDED' AND b.end_reason IN ('HOST','TIME_LIMIT')
             AND b.ended_at > :cutoff AND b.replay_deleted_at IS NULL
             AND EXISTS (SELECT 1 FROM broadcast_videos v WHERE v.broadcast_id = b.id))
            """;
    private static final String PUBLIC_SHOW = "(b.status = 'LIVE' OR " + REPLAY + ")";
    private final JdbcClient jdbc;
    private final RecordingSettings recording;

    ShowcaseService(JdbcClient jdbc, RecordingSettings recording) {
        this.jdbc = jdbc;
        this.recording = recording;
    }

    List<Show> replays(Long productId) {
        return shows(null, productId, Instant.now());
    }

    Profile profile(long id, Long before) {
        Person person =
                jdbc.sql(
                                "SELECT nickname, role FROM members WHERE id = :id AND role IN ('COMPANY','SHOWHOST')")
                        .param("id", id)
                        .query(Person.class)
                        .optional()
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Instant now = Instant.now();
        List<Show> shows = shows(id, null, now);
        boolean seller = person.role() == Role.COMPANY;
        if (shows.isEmpty()
                && !(seller
                        && jdbc.sql("SELECT EXISTS (SELECT 1 FROM products WHERE company_id = :id)")
                                .param("id", id)
                                .query(Boolean.class)
                                .single())) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        List<Product> products = products(id, seller, before, now);
        boolean more = products.size() > PAGE_SIZE;
        return new Profile(
                person.nickname(),
                person.role(),
                shows,
                more ? products.subList(0, PAGE_SIZE) : products,
                more ? products.get(PAGE_SIZE - 1).id() : null);
    }

    private List<Show> shows(Long member, Long product, Instant now) {
        String condition =
                member == null
                        ? REPLAY
                        : PUBLIC_SHOW + " AND (b.company_id = :member OR b.host_id = :member)";
        if (product != null)
            condition +=
                    " AND EXISTS (SELECT 1 FROM broadcast_products bp WHERE bp.broadcast_id = b.id AND bp.product_id = :product)";
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, b.company_id, c.nickname AS company_nickname, b.host_id, h.nickname AS host_nickname,
                               b.started_at,b.ended_at,
                               (SELECT p.image_url FROM broadcast_products bp JOIN products p ON p.id=bp.product_id
                                WHERE bp.broadcast_id=b.id ORDER BY bp.position LIMIT 1) AS image_url,
                               (SELECT count(*) FROM broadcast_products bp WHERE bp.broadcast_id=b.id) AS product_count
                        FROM broadcasts b JOIN members c ON c.id=b.company_id JOIN members h ON h.id=b.host_id
                        WHERE %s
                        ORDER BY b.ended_at DESC NULLS FIRST, b.started_at DESC, b.id DESC LIMIT 20
                        """
                                .formatted(condition))
                .param("recording", recording.enabled())
                .param("cutoff", Timestamp.from(now.minus(ReplayManagement.RETENTION)))
                .param("member", member)
                .param("product", product)
                .query(Show.class)
                .list();
    }

    private List<Product> products(long id, boolean seller, Long before, Instant now) {
        String condition =
                seller
                        ? "p.company_id = :id"
                        : """
                        EXISTS (SELECT 1 FROM broadcast_events e JOIN broadcasts b ON b.id=e.broadcast_id
                                WHERE e.product_id=p.id AND e.type='PRODUCT_CHANGED' AND b.host_id=:id AND %s)
                        """
                                .formatted(PUBLIC_SHOW);
        return jdbc.sql(
                        """
                        SELECT p.id,p.name,p.image_url,p.price,c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o WHERE o.product_id=p.id AND o.stock>0) AS sold_out
                        FROM products p JOIN members c ON c.id=p.company_id
                        WHERE %s AND p.id < :before ORDER BY p.id DESC LIMIT :size
                        """
                                .formatted(condition))
                .param("id", id)
                .param("before", before == null ? Long.MAX_VALUE : before)
                .param("size", PAGE_SIZE + 1)
                .param("recording", recording.enabled())
                .param("cutoff", Timestamp.from(now.minus(ReplayManagement.RETENTION)))
                .query(Product.class)
                .list();
    }
}
