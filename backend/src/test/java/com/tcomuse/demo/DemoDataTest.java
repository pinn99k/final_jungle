package com.tcomuse.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.IntegrationTest;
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
    @DisplayName("T-06 앱을 다시 켜도 시연 자료가 늘지 않는다")
    void addsOnlyOnce() {
        JsonNode before = Browser.visit(port).get("/api/dev/demo").data();
        int productsBefore = products();

        demoData.run(new DefaultApplicationArguments());

        assertThat(Browser.visit(port).get("/api/dev/demo").data()).isEqualTo(before);
        assertThat(products()).isEqualTo(productsBefore).isEqualTo(3);
    }

    @Test
    @DisplayName("T-06 네 역할의 회원이 있고, 시작 전, 방송 중, 끝난 방송이 하나씩 있다")
    void hasEveryRoleAndStatus() {
        JsonNode demo = Browser.visit(port).get("/api/dev/demo").data();

        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT role FROM members
                                        WHERE email IN ('showhost@tcomuse.test', 'buyer@tcomuse.test',
                                            'company@tcomuse.test', 'admin@tcomuse.test') ORDER BY id
                                        """)
                                .query(String.class)
                                .list())
                .containsExactly("SHOWHOST", "BUYER", "COMPANY", "ADMIN");
        JsonNode live =
                Browser.visit(port)
                        .get("/api/broadcasts/" + demo.path("broadcastId").asLong())
                        .data();
        assertThat(live.path("status").asText()).isEqualTo("LIVE");
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT b.status FROM broadcasts b JOIN members m ON m.id = b.host_id
                                        WHERE m.email = 'showhost@tcomuse.test' ORDER BY b.id
                                        """)
                                .query(String.class)
                                .list())
                .containsExactly("LIVE", "SCHEDULED", "ENDED");
    }

    private int products() {
        return jdbc.sql(
                        """
                        SELECT count(*) FROM products p JOIN members m ON m.id = p.company_id
                        WHERE m.email = 'company@tcomuse.test'
                        """)
                .query(Integer.class)
                .single();
    }
}
