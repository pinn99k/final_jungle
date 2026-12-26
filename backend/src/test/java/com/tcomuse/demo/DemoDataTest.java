package com.tcomuse.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.util.RawValue;
import com.tcomuse.support.Browser;
import com.tcomuse.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class DemoDataTest {

    @LocalServerPort private int port;
    @Autowired private DemoDataInitializer demoData;
    @Autowired private JdbcClient jdbc;

    @Test
    @DisplayName("T-11 시연 자료를 여러 번 넣어도 상품이 늘지 않고, 재고와 켤 수 있는 방송이 처음으로 돌아온다")
    void sameStateEveryTime() {
        Browser host = Browser.login(port, Browser.HOST);
        long id = readyDemoBroadcast();
        host.post("/api/broadcasts/" + id + "/start");
        host.post("/api/broadcasts/" + id + "/end");
        var padding = host.get("/api/broadcasts/" + id).data().at("/products/1");
        String order =
                """
                {"items":[{"optionId":%s,"quantity":5,"unitPrice":%s}]}\
                """
                        .formatted(padding.at("/options/0/id"), padding.path("price"));
        assertThat(padding.path("name").asText()).isEqualTo("숏 패딩");
        assertThat(
                        Browser.login(port, Browser.BUYER)
                                .order(UUID.randomUUID(), new RawValue(order))
                                .status())
                .isEqualTo(201);

        demoData.run(new DefaultApplicationArguments());
        demoData.run(new DefaultApplicationArguments());

        assertThat(readyCount()).isEqualTo(3);
        var next = host.get("/api/broadcasts/" + readyDemoBroadcast()).data();
        assertThat(next.path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(next.path("products").findValuesAsText("stock")).containsExactly("10", "5", "1");
        assertThat(next.at("/products/1/id")).isEqualTo(padding.path("id"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM products WHERE name = '숏 패딩'")
                                .query(Integer.class)
                                .single())
                .isEqualTo(1);
    }

    private int readyCount() {
        return jdbc.sql(
                        """
                        SELECT count(*) FROM broadcasts
                        WHERE title = '겨울 옷 특가' AND status = 'SCHEDULED'
                        """)
                .query(Integer.class)
                .single();
    }

    private long readyDemoBroadcast() {
        return jdbc.sql(
                        """
                        SELECT max(id) FROM broadcasts
                        WHERE title = '겨울 옷 특가' AND status = 'SCHEDULED'
                        """)
                .query(Long.class)
                .single();
    }
}
