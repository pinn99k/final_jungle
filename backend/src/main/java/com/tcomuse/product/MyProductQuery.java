package com.tcomuse.product;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 기업이 자기가 올린 상품을 읽는다. */
@Repository
class MyProductQuery {

    private final JdbcClient jdbc;

    MyProductQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 최근에 올린 상품이 앞에 온다. */
    List<MyProductResponse> findAll(long companyId) {
        return jdbc.sql(
                        """
                        SELECT id, name, image_url, price FROM products
                        WHERE company_id = :company
                        ORDER BY id DESC
                        """)
                .param("company", companyId)
                .query(MyProductResponse.class)
                .list();
    }
}
