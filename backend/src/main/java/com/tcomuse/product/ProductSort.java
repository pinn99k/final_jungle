package com.tcomuse.product;

/** 상품 목록과 찾은 상품의 순서. 같은 자리에서는 최근에 올린 것이 앞에 온다. */
public enum ProductSort {
    NEWEST,
    /** 최근 7일 동안 산 사람이 많은 것부터. 산 사람이 없는 상품은 그 뒤에 최근 것부터 온다. */
    TRENDING,
    /** 지금까지 산 사람이 많은 것부터. */
    POPULAR,
    PRICE_LOW,
    PRICE_HIGH;

    /**
     * 산 상품과 산 사람 수({@code product_id}, {@code buyers})를 세는 SQL. 한 사람이 여러 번, 여러 개를 사도 한 번으로 세고, 산 것을
     * 모두 취소했으면 세지 않는다. 인기순이 아니면 셀 것이 없어 {@code null}이다.
     *
     * <p>볼 때마다 주문에서 센다. 언제 표로 옮길지는 docs/adr.md #353에 있다.
     */
    public String buyers() {
        String since =
                switch (this) {
                    case TRENDING -> "AND r.ordered_at > now() - INTERVAL '7 days'";
                    case POPULAR -> "";
                    case NEWEST, PRICE_LOW, PRICE_HIGH -> null;
                };
        if (since == null) {
            return null;
        }
        return """
        SELECT o.product_id, count(DISTINCT r.buyer_id)::int AS buyers
        FROM orders r
        JOIN order_items i ON i.order_id = r.id
        JOIN product_options o ON o.id = i.option_id
        WHERE r.status = 'PAID' AND i.canceled_quantity < i.quantity %s
        GROUP BY o.product_id
        """
                .formatted(since);
    }
}
