package com.tcomuse.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class OrderInquiryTest {
    private static final String INBOX = "/api/seller/order-inquiries";
    @LocalServerPort int port;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;
    Product a, b;
    Browser buyer, seller;
    long buyerId, order;
    String path;

    @BeforeEach
    void setUp() {
        a = fixtures.product(3000, 10);
        b = fixtures.product(4000, 10);
        buyerId = fixtures.member(Role.BUYER);
        buyer = Browser.as(port, buyerId);
        seller = Browser.as(port, a.companyId());
        var result = buyer.order(UUID.randomUUID(), Map.of("items", List.of(item(a), item(b))));
        assertThat(result.status()).isEqualTo(201);
        order = result.data().path("orderId").asLong();
        path = url(order, a);
    }

    private Object item(Product p) {
        return Map.of("optionId", p.optionId(), "unitPrice", p.price(), "quantity", 1);
    }

    private String url(long id, Product p) {
        return "/api/orders/" + id + "/inquiries/" + p.companyId();
    }

    private Object post(String text, long last, boolean start) {
        return Map.of("body", text, "lastMessageId", last, "startNew", start);
    }

    private long last() {
        var messages = buyer.get(path).data().path("messages");
        return messages.get(messages.size() - 1).path("id").asLong();
    }

    @Test
    @DisplayName("T-362-1 결제된 주문의 구매자와 해당 판매 기업만 대화를 읽고 쓴다")
    void privateConversation() {
        assertThat(
                        buyer.get("/api/orders/" + order)
                                .data()
                                .at("/items/0/inquirySeller/id")
                                .asLong())
                .isEqualTo(a.companyId());
        assertThat(buyer.get(path).data().path("status").asText()).isEqualTo("NEW");
        assertThat(buyer.post(path, post("첫 문의", 0, true)).status()).isEqualTo(200);
        long message = last();
        assertThat(buyer.post(url(order, b), post("다른 문의", 0, true)).status()).isEqualTo(200);
        var other = Browser.as(port, b.companyId());
        var data = seller.get(path).data();
        assertThat(data.at("/messages/0/body").asText()).isEqualTo("첫 문의");
        assertThat(data.at("/messages/0").fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder("id", "inquiryId", "author", "body", "createdAt");
        assertThat(data.toString()).doesNotContain("다른 문의", "buyerId", "address", "phone");
        assertThat(seller.get(INBOX).data().path("entries").size()).isOne();
        assertThat(other.get(url(order, b)).data().path("messages").size()).isOne();
        for (var visitor :
                List.of(
                        other,
                        Browser.as(port, fixtures.member(Role.BUYER)),
                        Browser.as(port, fixtures.member(Role.COMPANY)))) {
            assertThat(visitor.get(path).status()).isEqualTo(404);
            assertThat(visitor.post(path, post("접근 불가", message, false)).status()).isEqualTo(404);
        }
        for (var role : List.of(Role.ADMIN, Role.SHOWHOST)) {
            var outsider = Browser.as(port, fixtures.member(role));
            assertThat(outsider.get(path).status()).isEqualTo(403);
            assertThat(outsider.post(path, post("접근 불가", message, false)).status()).isEqualTo(403);
        }
        assertThat(Browser.visit(port).get(path).status()).isEqualTo(401);
        assertThat(buyer.get(INBOX).status()).isEqualTo(403);
        assertThat(buyer.get(url(order, fixtures.product(1400, 1))).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-362-2 추가 질문 뒤 다시 답변을 기다리고 마지막 답변 7일 뒤에는 새 문의만 연다")
    void closesAfterAnswer() {
        assertThat(buyer.cancelAll(order).status()).isEqualTo(200);
        assertThat(buyer.post(path, post("  취소 문의  ", 0, true)).status()).isEqualTo(200);
        assertThat(seller.post(path, post("확인했습니다", last(), false)).status()).isEqualTo(200);
        assertThat(buyer.get(path).data().path("status").asText()).isEqualTo("ANSWERED");
        assertThat(buyer.post(path, post("추가 질문", last(), false)).status()).isEqualTo(200);
        assertThat(seller.get(INBOX).data().at("/entries/0/status").asText()).isEqualTo("WAITING");
        assertThat(seller.post(path, post("두 번째 답변", last(), false)).status()).isEqualTo(200);
        long lastId = last();
        Instant now = Instant.now();
        Instant week = now.minus(Duration.ofDays(7));
        assertThat(OrderInquiryService.status(week.plusNanos(1), now))
                .isEqualTo(OrderInquiryService.Status.ANSWERED);
        assertThat(OrderInquiryService.status(week, now))
                .isEqualTo(OrderInquiryService.Status.CLOSED);
        jdbc.sql(
                        "UPDATE order_inquiry_messages SET created_at = now() - interval '7 days' WHERE id=:id")
                .param("id", lastId)
                .update();
        jdbc.sql(
                        "UPDATE order_inquiries SET answered_at=now() - interval '7 days' WHERE order_id=:id")
                .param("id", order)
                .update();
        assertThat(buyer.get(path).data().path("status").asText()).isEqualTo("CLOSED");
        assertThat(seller.get(INBOX).data().at("/entries/0/status").asText()).isEqualTo("CLOSED");
        assertThat(buyer.post(path, post("늦은 글", lastId, false)).status()).isEqualTo(409);
        assertThat(seller.post(path, post("닫힌 글", lastId, false)).status()).isEqualTo(409);
        assertThat(buyer.post(path, post("새 질문", lastId, true)).status()).isEqualTo(200);
        var data = buyer.get(path).data();
        assertThat(data.at("/messages/0/body").asText()).isEqualTo("취소 문의");
        assertThat(data.at("/messages/4/inquiryId")).isNotEqualTo(data.at("/messages/0/inquiryId"));
        assertThat(seller.get(INBOX).data().path("entries").size()).isOne();
    }

    @Test
    @DisplayName("T-362-3 같은 마지막 글을 보고 동시에 보낸 질문과 답변은 하나만 쓴다")
    void firstWins() throws Exception {
        race(0, true);
        race(last(), false);
        assertThat(buyer.get(path).data().path("messages").size()).isEqualTo(2);
    }

    private void race(long expected, boolean start) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var second = Browser.as(port, start ? buyerId : a.companyId());
            var first =
                    pool.submit(() -> {
                        barrier.await(8, TimeUnit.SECONDS);
                        return buyer.post(path, post("하나", expected, start)).status();
                    });
            barrier.await(8, TimeUnit.SECONDS);
            int status = second.post(path, post("둘", expected, start)).status();
            assertThat(List.of(first.get(12, TimeUnit.SECONDS), status))
                    .containsExactlyInAnyOrder(200, 409);
        }
    }

    @Test
    @DisplayName("T-362-4 전각 공백만 쓴 문의와 답변은 거절하고 내용이 있으면 앞뒤 공백만 뺀다")
    void rejectsBlankInquiryAndReply() {
        var question = buyer.post(path, post("\u3000", 0, true));
        assertThat(question.status()).isEqualTo(400);
        assertThat(question.errorCode()).isEqualTo("VALIDATION_ERROR");

        assertThat(buyer.post(path, post("\u3000배송 문의\u3000", 0, true)).status()).isEqualTo(200);
        var reply = seller.post(path, post(" \u3000 ", last(), false));
        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.errorCode()).isEqualTo("VALIDATION_ERROR");

        var data = seller.get(path).data();
        assertThat(data.path("status").asText()).isEqualTo("WAITING");
        assertThat(data.path("messages").size()).isOne();
        assertThat(data.at("/messages/0/body").asText()).isEqualTo("배송 문의");
    }

    @Test
    @DisplayName("T-362-4 임시 계정, 미승인 주문과 잘못된 본문은 거절하고 탈퇴한 사람의 대화는 지운다")
    void limitsAndWithdrawal() {
        var pending = buyer.place(UUID.randomUUID(), Map.of("items", List.of(item(a))));
        assertThat(pending.status()).isEqualTo(201);
        assertThat(
                        buyer.post(
                                        url(pending.data().path("orderId").asLong(), a),
                                        post("질문", 0, true))
                                .status())
                .isEqualTo(404);
        assertThat(buyer.abandon(pending).status()).isEqualTo(200);
        for (String text : List.of("  ", "가".repeat(1001), "본문\0끝"))
            assertThat(buyer.post(path, post(text, 0, true)).status()).isEqualTo(400);
        var temp = Browser.visit(port);
        assertThat(
                        temp.post(
                                        "/api/auth/guest",
                                        Map.of("termsVersion", "2027-01-01", "over14", true))
                                .status())
                .isBetween(200, 201);
        var paid = temp.order(UUID.randomUUID(), Map.of("items", List.of(item(a))));
        assertThat(paid.status()).isEqualTo(201);
        String guestPath = url(paid.data().path("orderId").asLong(), a);
        assertThat(temp.post(guestPath, post("질문", 0, true)).status()).isEqualTo(404);
        assertThat(temp.get(guestPath).status()).isEqualTo(404);
        assertThat(buyer.post(path, post("가".repeat(1000), 0, true)).status()).isEqualTo(200);
        long id = last();
        assertThat(seller.post(path, post("답변", id, false)).status()).isEqualTo(200);
        assertThat(
                        buyer.post(
                                        "/api/auth/me/withdrawal",
                                        Map.of("password", "only-for-this-test"))
                                .status())
                .isEqualTo(200);
        assertThat(seller.get(path).status()).isEqualTo(404);
        assertThat(seller.get(INBOX).data().path("entries").size()).isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM order_inquiries WHERE order_id=:id")
                                .param("id", order)
                                .query(Integer.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM order_inquiry_messages WHERE id=:id")
                                .param("id", id)
                                .query(Integer.class)
                                .single())
                .isZero();
    }
}
