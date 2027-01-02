package com.tcomuse.inquiry;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class OfficialQaTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;

    @Test
    @DisplayName("T-486-1 판매자만 확인한 문구를 공개하고 개인 원문과 다르게 관리한다")
    void separateFromPrivateQuestion() {
        var product = fixtures.product(29000, 5);
        var buyer = Browser.as(port, fixtures.member(Role.BUYER));
        var guest = Browser.visit(port);
        var seller = Browser.as(port, product.companyId());
        var other = Browser.as(port, fixtures.member(Role.COMPANY));
        var base = "/api/products/" + product.id();
        var list = base + "/qas";
        String personal = "제가 받은 상품은 세탁해도 되나요?";
        long inquiry =
                buyer.post(
                                base + "/inquiries",
                                Map.of("question", personal, "requestId", UUID.randomUUID()))
                        .data()
                        .get("id")
                        .asLong();
        var create = "/api/seller/inquiries/" + inquiry + "/qa";
        var draft =
                Map.of("question", "세탁 방법은 무엇인가요?", "answer", "찬물 손세탁만 가능합니다.", "confirmed", true);
        assertThat(seller.post(create, draft).status()).isEqualTo(404);
        assertThat(
                        seller.post(
                                        "/api/seller/inquiries/answers",
                                        Map.of(
                                                "inquiryIds",
                                                List.of(inquiry),
                                                "answer",
                                                "문의 주신 옷은 손세탁하세요."))
                                .status())
                .isEqualTo(200);
        assertThat(guest.get(list).data()).isEmpty();
        assertThat(other.post(create, draft).status()).isEqualTo(404);
        assertThat(buyer.post(create, draft).status()).isEqualTo(403);
        assertThat(seller.post(create, Map.of("question", "옷 관리", "answer", "손세탁")).status())
                .isEqualTo(400);
        for (var q :
                List.of(
                        personal,
                        personal.replace(" ", ""),
                        "참고: 문의주신 옷은 손세탁하세요!",
                        "메일 test@example.invalid")) {
            assertThat(
                            seller.post(
                                            create,
                                            Map.of(
                                                    "question",
                                                    q,
                                                    "answer",
                                                    "손세탁",
                                                    "confirmed",
                                                    true))
                                    .status())
                    .isEqualTo(400);
        }
        assertThat(
                        seller.post(
                                        create,
                                        Map.of(
                                                "question",
                                                "옷 세탁은 어떻게 하나요?",
                                                "answer",
                                                "문의 주신 옷은 손세탁하세요.",
                                                "confirmed",
                                                true))
                                .status())
                .isEqualTo(400);
        var posted = seller.post(create, draft);
        assertThat(posted.status()).isEqualTo(200);
        long id = posted.data().get("id").asLong();
        assertThat(posted.data().path("revision").asInt()).isEqualTo(1);
        assertThat(guest.get(list).data().get(0)).isEqualTo(posted.data());
        assertThat(guest.get(list).data().toString()).doesNotContain(personal, "memberId", "문의 주신");
        assertThat(seller.post(create, draft).status()).isEqualTo(409);
        String item = "/api/seller/products/" + product.id() + "/qas/" + id;
        var edited =
                Map.of(
                        "question",
                        "세탁 방법",
                        "answer",
                        "30도 이하에서 손세탁하세요.",
                        "revision",
                        1,
                        "confirmed",
                        true);
        assertThat(other.put(item, edited).status()).isEqualTo(404);
        assertThat(other.delete(item + "?revision=1").status()).isEqualTo(404);
        assertThat(seller.put(item, edited).data().path("revision").asInt()).isEqualTo(2);
        assertThat(seller.put(item, edited).status()).isEqualTo(409);
        assertThat(seller.delete(item + "?revision=1").status()).isEqualTo(409);
        assertThat(buyer.get("/api/inquiries/" + inquiry).data().get("answer").asText())
                .isEqualTo("문의 주신 옷은 손세탁하세요.");
        assertThat(
                        buyer.post(
                                        "/api/auth/me/withdrawal",
                                        Map.of("password", "only-for-this-test"))
                                .status())
                .isEqualTo(200);
        assertThat(guest.get(list).data().at("/0/answer").asText()).contains("30도");
        jdbc.sql("UPDATE products SET review_held=true WHERE id=?").param(product.id()).update();
        assertThat(guest.get(list).data()).isEmpty();
        assertThat(seller.delete(item + "?revision=2").status()).isEqualTo(200);
        jdbc.sql("UPDATE products SET review_held=false WHERE id=?").param(product.id()).update();
        assertThat(guest.get(list).data()).isEmpty();
    }
}
