package com.tcomuse.product;

import com.tcomuse.product.ProductDetailResponse.LiveBroadcast;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 누구나 둘러보는 상품을 읽는다. 기업이 자기 상품을 다루는 것은 {@link ProductStore}다. */
@Repository
class ProductCatalogQuery {

    private record ProductRow(
            long id,
            String name,
            String imageUrl,
            int price,
            String companyNickname,
            boolean soldOut,
            String material,
            String care,
            String sizeGuide) {}

    private final JdbcClient jdbc;

    ProductCatalogQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * {@code before}보다 먼저 올린 상품을 최근 것부터 {@code limit}개. 몇 번째부터인지가 아니라 번호로 이어 읽는다. 상품이 50만 개여도 뒤쪽이
     * 느려지지 않고(R-111), 읽는 사이에 새 상품이 올라와도 같은 상품이 두 번 나오지 않는다.
     *
     * <p>상품을 먼저 {@code limit}개로 자른 뒤 나머지를 붙인다. 한꺼번에 붙이면 상품을 많이 넣은 직후(통계가 아직 없을 때) 옵션 50만 줄을 통째로
     * 읽는다.
     */
    List<ProductCardResponse> findBefore(long before, int limit) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price, c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o
                                           WHERE o.product_id = p.id AND o.stock > 0) AS sold_out,
                               (SELECT b.id FROM broadcasts b
                                JOIN broadcast_products bp ON bp.broadcast_id = b.id
                                WHERE b.status = 'LIVE' AND bp.product_id = p.id
                                ORDER BY b.started_at DESC, b.id DESC
                                LIMIT 1) AS broadcast_id
                        FROM (SELECT id, name, image_url, price, company_id
                              FROM products
                              WHERE id < :before
                              ORDER BY id DESC
                              LIMIT :limit) p
                        JOIN members c ON c.id = p.company_id
                        ORDER BY p.id DESC
                        """)
                .param("before", before)
                .param("limit", limit)
                .query(ProductCardResponse.class)
                .list();
    }

    Optional<ProductDetailResponse> find(long id) {
        return jdbc.sql(
                        """
                        SELECT p.id, p.name, p.image_url, p.price, c.nickname AS company_nickname,
                               NOT EXISTS (SELECT 1 FROM product_options o
                                           WHERE o.product_id = p.id AND o.stock > 0) AS sold_out,
                               p.material, p.care, p.size_guide
                        FROM products p JOIN members c ON c.id = p.company_id
                        WHERE p.id = :id
                        """)
                .param("id", id)
                .query(ProductRow.class)
                .optional()
                .map(row ->
                        new ProductDetailResponse(
                                row.id(),
                                row.name(),
                                row.imageUrl(),
                                row.price(),
                                row.companyNickname(),
                                row.soldOut(),
                                row.material(),
                                row.care(),
                                row.sizeGuide(),
                                findLiveBroadcasts(id)));
    }

    /** 최근에 켠 방송이 앞에 온다. */
    private List<LiveBroadcast> findLiveBroadcasts(long productId) {
        return jdbc.sql(
                        """
                        SELECT b.id, b.title, host.nickname AS host_nickname
                        FROM broadcasts b
                        JOIN broadcast_products bp ON bp.broadcast_id = b.id
                        JOIN members host ON host.id = b.host_id
                        WHERE b.status = 'LIVE' AND bp.product_id = :product
                        ORDER BY b.started_at DESC, b.id DESC
                        """)
                .param("product", productId)
                .query(LiveBroadcast.class)
                .list();
    }
}
