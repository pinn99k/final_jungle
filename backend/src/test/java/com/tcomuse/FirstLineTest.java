package com.tcomuse;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Broadcast;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/** 방송을 켜서 리포트를 볼 때까지 서버가 하는 일을 한 줄로 이어 확인한다. */
@IntegrationTest
class FirstLineTest {

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;

    @Test
    @DisplayName("T-01 방송을 켜서 리포트를 볼 때까지 한 줄로 이어진다")
    void fromStartToReport() {
        Broadcast broadcast =
                fixtures.broadcast(fixtures.product(39_000, 10), fixtures.product(90_000, 5));
        String path = "/api/broadcasts/" + broadcast.id();
        Browser host = Browser.login(port, Browser.HOST);
        Browser buyer = Browser.login(port, Browser.BUYER);

        assertThat(host.get("/api/broadcasts/mine").data().findValuesAsText("id"))
                .contains(String.valueOf(broadcast.id()));
        assertThat(host.post(path + "/start").data().path("status").asText()).isEqualTo("LIVE");

        // 로그인하지 않은 사람도 첫 화면에서 찾아 들어온다.
        Browser visitor = Browser.visit(port);
        JsonNode card = liveCard(visitor, broadcast.id());
        assertThat(card.path("hostNickname").asText()).isEqualTo("쇼호스트");
        assertThat(card.at("/product/price").asInt()).as("첫 상품이 보인다").isEqualTo(39_000);

        var news = buyer.connect().listen("/sub/broadcasts/" + broadcast.id());
        assertThat(visitor.get(path).data().path("current").isNull()).isTrue();
        assertThat(visitor.post(path + "/entries", Map.of("visitorId", UUID.randomUUID())).status())
                .isEqualTo(200);
        assertThat(buyer.post(path + "/entries", Map.of("visitorId", UUID.randomUUID())).status())
                .isEqualTo(200);

        host.post(path + "/current-product", Map.of("productId", broadcast.product(1).id()));
        JsonNode changed = LiveSocket.next(news);
        assertThat(changed.path("type").asText()).isEqualTo("PRODUCT_CHANGED");
        assertThat(changed.at("/data/productId").asLong()).isEqualTo(broadcast.product(1).id());
        assertThat(visitor.get(path).data().path("current")).isEqualTo(changed.path("data"));
        assertThat(liveCard(visitor, broadcast.id()).at("/product/price").asInt())
                .isEqualTo(90_000);

        Answer order =
                buyer.order(
                        UUID.randomUUID(),
                        Map.of(
                                "broadcastId",
                                broadcast.id(),
                                "items",
                                List.of(
                                        Map.of(
                                                "optionId",
                                                broadcast.product(1).optionId(),
                                                "quantity",
                                                2,
                                                "unitPrice",
                                                90_000))));
        assertThat(order.status()).isEqualTo(201);
        assertThat(order.data().path("totalAmount").asInt()).isEqualTo(180_000);
        assertThat(fixtures.stock(broadcast.product(1))).isEqualTo(3);

        assertThat(host.post(path + "/end").data().path("endReason").asText()).isEqualTo("HOST");
        assertThat(LiveSocket.next(news).path("type").asText()).isEqualTo("BROADCAST_ENDED");
        assertThat(visitor.get("/api/broadcasts").data().findValuesAsText("id"))
                .as("끝난 방송은 첫 화면에서 빠진다")
                .doesNotContain(String.valueOf(broadcast.id()));

        JsonNode report = host.get(path + "/report").data();
        assertThat(report.path("visitorCount").asInt()).isEqualTo(2);
        assertThat(report.path("orderCount").asInt()).isEqualTo(1);
        assertThat(report.path("salesAmount").asInt()).isEqualTo(180_000);
        assertThat(report.path("endReason").asText()).isEqualTo("HOST");
        assertThat(fixtures.events(broadcast))
                .containsExactly("STARTED", "ENTERED", "ENTERED", "PRODUCT_CHANGED", "ENDED");
    }

    private static JsonNode liveCard(Browser browser, long broadcastId) {
        for (JsonNode card : browser.get("/api/broadcasts").data()) {
            if (card.path("id").asLong() == broadcastId) {
                return card;
            }
        }
        throw new AssertionError("첫 화면에 방송이 없다");
    }
}
