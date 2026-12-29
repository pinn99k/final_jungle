package com.tcomuse.recruitment;

import com.tcomuse.recruitment.RecruitmentResponse.Product;
import java.sql.Timestamp;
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

    private static final String IS_OPEN = "(r.closed_at IS NULL AND r.apply_until > now())";

    private static final String SELECT =
            """
            SELECT r.id, c.nickname AS company_nickname, r.broadcast_on, r.pay, r.description,
                   r.apply_until, %s AS open
            FROM recruitments r
            JOIN members c ON c.id = r.company_id
            """
                    .formatted(IS_OPEN);

    private record Row(
            long id,
            String companyNickname,
            LocalDate broadcastOn,
            int pay,
            String description,
            Instant applyUntil,
            boolean open) {}

    private record ProductRow(
            long recruitmentId, long id, String name, String imageUrl, int price) {}

    private final JdbcClient jdbc;

    RecruitmentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code before}보다 먼저 올린 모집 중인 글을 최근 것부터. */
    List<RecruitmentResponse> findOpenBefore(long before, int limit) {
        return withProducts(
                jdbc.sql(
                                SELECT
                                        + "WHERE r.id < :before AND "
                                        + IS_OPEN
                                        + " ORDER BY r.id DESC LIMIT :limit")
                        .param("before", before)
                        .param("limit", limit)
                        .query(Row.class)
                        .list());
    }

    /** 이 기업이 올린 글. 마감된 글도 나온다. */
    List<RecruitmentResponse> findAll(long companyId) {
        return withProducts(
                jdbc.sql(SELECT + "WHERE r.company_id = :company ORDER BY r.id DESC")
                        .param("company", companyId)
                        .query(Row.class)
                        .list());
    }

    Optional<RecruitmentResponse> find(long id) {
        return only(jdbc.sql(SELECT + "WHERE r.id = :id").param("id", id));
    }

    Optional<RecruitmentResponse> findOwn(long companyId, long id) {
        return only(
                jdbc.sql(SELECT + "WHERE r.id = :id AND r.company_id = :company")
                        .param("id", id)
                        .param("company", companyId));
    }

    /** 이 요청 번호로 이미 올린 글. */
    Optional<RecruitmentResponse> findPosted(long companyId, UUID requestId) {
        return only(
                jdbc.sql(SELECT + "WHERE r.company_id = :company AND r.request_id = :request")
                        .param("company", companyId)
                        .param("request", requestId));
    }

    /** 모두 이 기업이 올린 상품인가. {@code productIds}에는 같은 번호가 두 번 없어야 한다. */
    boolean ownsAll(long companyId, List<Long> productIds) {
        int owned =
                jdbc.sql(
                                """
                                SELECT count(*) FROM products
                                WHERE company_id = :company AND id IN (:ids)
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

    /** 모집 중일 때만 마감한다. 이미 마감된 글에는 처음 마감한 때가 남는다. */
    void close(long companyId, long id) {
        jdbc.sql(
                        """
                        UPDATE recruitments r SET closed_at = now()
                        WHERE r.id = :id AND r.company_id = :company AND
                        """
                                + IS_OPEN)
                .param("id", id)
                .param("company", companyId)
                .update();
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
                                JOIN products p ON p.id = rp.product_id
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
                                products.get(row.id())))
                .toList();
    }
}
