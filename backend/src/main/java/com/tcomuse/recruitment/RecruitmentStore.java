package com.tcomuse.recruitment;

import com.tcomuse.notification.NotificationKind;
import com.tcomuse.recruitment.RecruitmentResponse.Application;
import com.tcomuse.recruitment.RecruitmentResponse.Product;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 모집 글을 저장하고 읽는다. 마감됐는지는 늘 DB의 시계로 견줘, 서버마다 시계가 달라도 같은 답이 나온다. */
@Repository
class RecruitmentStore {

    /** 읽는 회원이 따로 없을 때의 번호. 아무의 지원도 붙지 않는다. */
    private static final long NOBODY = 0;

    private static final String IS_OPEN = "(r.closed_at IS NULL AND r.apply_until > now())";

    /** :viewer는 글을 읽는 회원이다. 그 사람의 지원만 붙고, 다른 사람의 지원은 섞이지 않는다. */
    private static final String SELECT =
            """
            SELECT r.id, c.nickname AS company_nickname, r.broadcast_on, r.pay, r.description,
                   r.apply_until, %s AS open, a.message, a.created_at AS applied_at
            FROM recruitments r
            JOIN members c ON c.id = r.company_id
            LEFT JOIN recruitment_applications a
                ON a.recruitment_id = r.id AND a.showhost_id = :viewer
            """
                    .formatted(IS_OPEN);

    private record Row(
            long id,
            String companyNickname,
            LocalDate broadcastOn,
            int pay,
            String description,
            Instant applyUntil,
            boolean open,
            String message,
            Instant appliedAt) {}

    private record ProductRow(
            long recruitmentId, long id, String name, String imageUrl, int price) {}

    private final JdbcClient jdbc;

    RecruitmentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code before}보다 먼저 올린 모집 중인 글을 최근 것부터. */
    List<RecruitmentResponse> findOpenBefore(long showhostId, long before, int limit) {
        return withProducts(
                jdbc.sql(
                                SELECT
                                        + "WHERE r.id < :before AND "
                                        + IS_OPEN
                                        + " ORDER BY r.id DESC LIMIT :limit")
                        .param("viewer", showhostId)
                        .param("before", before)
                        .param("limit", limit)
                        .query(Row.class)
                        .list());
    }

    /** 이 기업이 올린 글. 마감된 글도 나온다. */
    List<RecruitmentResponse> findAll(long companyId) {
        return withProducts(
                jdbc.sql(SELECT + "WHERE r.company_id = :company ORDER BY r.id DESC")
                        .param("viewer", companyId)
                        .param("company", companyId)
                        .query(Row.class)
                        .list());
    }

    /** 이 쇼호스트가 지원한 글을 최근에 지원한 것부터. 마감된 글도 나온다. */
    List<RecruitmentResponse> findApplied(long showhostId) {
        return withProducts(
                jdbc.sql(
                                SELECT
                                        + "WHERE a.showhost_id IS NOT NULL"
                                        + " ORDER BY a.created_at DESC, r.id DESC")
                        .param("viewer", showhostId)
                        .query(Row.class)
                        .list());
    }

    /** 쇼호스트가 보는 글. */
    Optional<RecruitmentResponse> find(long showhostId, long id) {
        return only(
                jdbc.sql(SELECT + "WHERE r.id = :id").param("viewer", showhostId).param("id", id));
    }

    Optional<RecruitmentResponse> findOwn(long companyId, long id) {
        return only(
                jdbc.sql(SELECT + "WHERE r.id = :id AND r.company_id = :company")
                        .param("viewer", companyId)
                        .param("id", id)
                        .param("company", companyId));
    }

    /** 이 요청 번호로 이미 올린 글. */
    Optional<RecruitmentResponse> findPosted(long companyId, UUID requestId) {
        return only(
                jdbc.sql(SELECT + "WHERE r.company_id = :company AND r.request_id = :request")
                        .param("viewer", companyId)
                        .param("company", companyId)
                        .param("request", requestId));
    }

    /** 재전송은 공개 상태와 관계없이 처음 저장한 소개 순서로 비교한다. */
    List<Long> originalProductIds(long recruitmentId) {
        return jdbc.sql(
                        """
                        SELECT product_id FROM recruitment_products
                        WHERE recruitment_id = :id ORDER BY position
                        """)
                .param("id", recruitmentId)
                .query(Long.class)
                .list();
    }

    /** 모두 이 기업이 올린 상품인가. {@code productIds}에는 같은 번호가 두 번 없어야 한다. */
    boolean ownsAll(long companyId, List<Long> productIds) {
        int owned =
                jdbc.sql(
                                """
                                SELECT count(*) FROM (
                                    SELECT id FROM published_products
                                    WHERE company_id = :company AND id IN (:ids)
                                    ORDER BY id FOR SHARE
                                ) owned
                                """)
                        .param("company", companyId)
                        .param("ids", productIds)
                        .query(Integer.class)
                        .single();
        return owned == productIds.size();
    }

    /**
     * 글과 소개할 상품을 함께 넣는다. 부르는 쪽이 트랜잭션을 연다.
     *
     * @return 같은 순간에 온 같은 요청이 먼저 저장됐으면 {@code false}
     */
    boolean add(long companyId, UUID requestId, RecruitmentRequest written) {
        Optional<Long> id =
                jdbc.sql(
                                """
                                INSERT INTO recruitments
                                    (company_id, request_id, broadcast_on, pay, description,
                                     apply_until, created_at)
                                VALUES
                                    (:company, :request, :broadcastOn, :pay, :description,
                                     :applyUntil, now())
                                ON CONFLICT (company_id, request_id) DO NOTHING
                                RETURNING id
                                """)
                        .param("company", companyId)
                        .param("request", requestId)
                        .param("broadcastOn", written.broadcastOn())
                        .param("pay", written.pay())
                        .param("description", written.description())
                        .param("applyUntil", Timestamp.from(written.applyUntil()))
                        .query(Long.class)
                        .optional();
        id.ifPresent(added -> addProducts(added, written.productIds()));
        return id.isPresent();
    }

    private void addProducts(long recruitmentId, List<Long> productIds) {
        jdbc.sql(
                        """
                        INSERT INTO recruitment_products (recruitment_id, product_id, position)
                        SELECT :recruitment, product_id, position
                        FROM unnest(:products::bigint[]) WITH ORDINALITY AS picked (product_id, position)
                        """)
                .param("recruitment", recruitmentId)
                .param("products", productIds.toArray(Long[]::new))
                .update();
    }

    /**
     * 모집 중일 때만 마감한다. 이미 마감된 글에는 처음 마감한 때가 남는다.
     *
     * @return 이번에 마감했으면 {@code true}
     */
    boolean close(long companyId, long id) {
        return jdbc.sql(
                                """
                                UPDATE recruitments r SET closed_at = now()
                                WHERE r.id = :id AND r.company_id = :company AND
                                """
                                        + IS_OPEN)
                        .param("id", id)
                        .param("company", companyId)
                        .update()
                == 1;
    }

    /**
     * 모집 중이면 글을 잠근다. 부르는 쪽의 트랜잭션이 끝날 때까지 아무도 마감하지 못한다. 마감이 먼저 시작됐으면 끝나기를 기다렸다가 다시 본다. 지원끼리는 서로 기다리지
     * 않는다.
     *
     * @return 마감됐거나 없는 글이면 {@code false}
     */
    boolean holdOpen(long id) {
        return jdbc.sql(
                        "SELECT r.id FROM recruitments r WHERE r.id = :id AND "
                                + IS_OPEN
                                + " FOR SHARE")
                .param("id", id)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    /** 이미 지원했으면 처음 것을 그대로 둔다. */
    void apply(long showhostId, long id, String message) {
        jdbc.sql(
                        """
                        INSERT INTO recruitment_applications
                            (recruitment_id, showhost_id, message, created_at)
                        VALUES (:recruitment, :showhost, :message, now())
                        ON CONFLICT (recruitment_id, showhost_id) DO NOTHING
                        """)
                .param("recruitment", id)
                .param("showhost", showhostId)
                .param("message", message, Types.VARCHAR)
                .update();
    }

    /** 이 글에 지원한 쇼호스트를 먼저 지원한 순서로. */
    List<ApplicantResponse> findApplicants(long id) {
        return jdbc.sql(
                        """
                        SELECT a.showhost_id, m.nickname, a.message, a.created_at AS applied_at
                        FROM recruitment_applications a
                        JOIN members m ON m.id = a.showhost_id
                        WHERE a.recruitment_id = :recruitment
                        ORDER BY a.created_at, a.showhost_id
                        """)
                .param("recruitment", id)
                .query(ApplicantResponse.class)
                .list();
    }

    /** 마감됐는데 아직 알리지 못한 지원자가 있는 글. 마감과 겹쳐 늦게 저장된 지원도 다음에 찾는다. */
    List<RecruitmentResponse> findClosedUnannounced() {
        return withProducts(
                jdbc.sql(
                                SELECT
                                        + "WHERE NOT "
                                        + IS_OPEN
                                        + "\n"
                                        + """
                                        AND EXISTS (
                                            SELECT 1 FROM recruitment_applications applied
                                            WHERE applied.recruitment_id = r.id
                                              AND NOT EXISTS (
                                                SELECT 1 FROM notifications n
                                                WHERE n.member_id = applied.showhost_id
                                                  AND n.kind = :kind
                                                  AND n.target_id = r.id))
                                        ORDER BY r.id
                                        """)
                        .param("viewer", NOBODY)
                        .param("kind", NotificationKind.RECRUITMENT_CLOSED.name())
                        .query(Row.class)
                        .list());
    }

    private Optional<RecruitmentResponse> only(JdbcClient.StatementSpec one) {
        return withProducts(one.query(Row.class).list()).stream().findFirst();
    }

    private List<RecruitmentResponse> withProducts(List<Row> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Product>> products =
                jdbc
                        .sql(
                                """
                                SELECT rp.recruitment_id, p.id, p.name, p.image_url, p.price
                                FROM recruitment_products rp
                                JOIN published_products p ON p.id = rp.product_id
                                WHERE rp.recruitment_id IN (:recruitments)
                                ORDER BY rp.recruitment_id, rp.position
                                """)
                        .param("recruitments", rows.stream().map(Row::id).toList())
                        .query(ProductRow.class)
                        // 바로 stream()을 부르면 닫을 때까지 DB 연결을 돌려주지 않는다.
                        .list()
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        ProductRow::recruitmentId,
                                        Collectors.mapping(
                                                row ->
                                                        new Product(
                                                                row.id(),
                                                                row.name(),
                                                                row.imageUrl(),
                                                                row.price()),
                                                Collectors.toList())));
        return rows.stream()
                .map(row ->
                        new RecruitmentResponse(
                                row.id(),
                                row.companyNickname(),
                                row.broadcastOn(),
                                row.pay(),
                                row.description(),
                                row.applyUntil(),
                                row.open(),
                                row.appliedAt() == null
                                        ? null
                                        : new Application(row.message(), row.appliedAt()),
                                products.getOrDefault(row.id(), List.of())))
                .toList();
    }
}
