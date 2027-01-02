package com.tcomuse.inquiry;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class InquiryTest {
    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    private Product product;
    private Browser buyer;
    private Browser seller;
    private String board;
    private static final String INBOX = "/api/seller/inquiries";
    private static final String MINE = "/api/inquiries";

    @BeforeEach
    void setup() {
        product = fixtures.product(19000, 4);
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
        seller = Browser.as(port, product.companyId());
        board = path(product);
    }

    private static String path(Product p) {
        return "/api/products/" + p.id() + "/inquiries";
    }

    private static long ask(Browser who, Product p, boolean visible) {
        var result =
                who.post(
                        path(p),
                        Map.of(
                                "requestId",
                                UUID.randomUUID(),
                                "optionId",
                                p.optionId(),
                                "question",
                                "물세탁 되나요?",
                                "isPublic",
                                visible));
        assertThat(result.status()).isEqualTo(200);
        return result.data().get("id").asLong();
    }

    private static int answer(Browser who, String text, Long... ids) {
        return who.post(INBOX + "/answers", Map.of("inquiryIds", List.of(ids), "answer", text))
                .status();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("T-354-11 잘못된 입력에 담긴 문의 원문도 응답이나 로그에 노출되지 않는다")
    void invalidBody(CapturedOutput output) {
        String marker = "invalid-private-" + UUID.randomUUID();
        var bad = buyer.post(board, Map.of("requestId", marker, "question", "상품 문의"));
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.body().toString()).doesNotContain(marker);
        assertThat(seller.post(INBOX + "/1/qa", Map.of("revision", marker)).status())
                .isEqualTo(400);
        assertThat(output.getAll()).doesNotContain(marker);
    }

    @Test
    @DisplayName("T-354-11 비공개 문의와 답은 작성자와 소유 기업만 보고 탈퇴하면 삭제한다")
    void privateEntry() {
        Browser other = Browser.as(port, fixtures.member(Role.BUYER));
        Browser stranger = Browser.as(port, fixtures.member(Role.COMPANY));
        Browser guest = Browser.visit(port);
        UUID request = UUID.randomUUID();
        var data = Map.of("requestId", request, "question", "세탁 방법이 궁금해요");
        assertThat(guest.post(board, data).status()).isEqualTo(401);
        assertThat(seller.post(board, data).status()).isEqualTo(403);
        var sent = buyer.post(board, data);
        assertThat(sent.status()).isEqualTo(200);
        long id = sent.data().get("id").asLong();
        assertThat(buyer.post(board, data).data()).isEqualTo(sent.data());
        assertThat(
                        buyer.post(
                                        board,
                                        Map.of(
                                                "requestId",
                                                request,
                                                "question",
                                                "세탁 방법이 궁금해요",
                                                "isPublic",
                                                true))
                                .status())
                .isEqualTo(409);
        assertThat(buyer.get(MINE).data().path("items")).hasSize(1);
        assertThat(other.get(MINE + "/" + id).status()).isEqualTo(404);
        assertThat(other.get(INBOX).status()).isEqualTo(403);
        assertThat(stranger.get(INBOX).data().path("items")).isEmpty();
        assertThat(answer(stranger, "잘못 보낸 답", id)).isEqualTo(404);
        assertThat(answer(buyer, "직접 답", id)).isEqualTo(403);
        assertThat(answer(seller, "손세탁하세요.", id)).isEqualTo(200);
        assertThat(seller.get(INBOX).data().path("items")).isEmpty();
        assertThat(seller.get(INBOX + "?answered=true").data().at("/items/0/id").asLong())
                .isEqualTo(id);
        for (Browser viewer : List.of(other, stranger, guest)) {
            var row = viewer.get(board).data().at("/items/0");
            assertThat(row.size()).isEqualTo(1);
            assertThat(row.path("hidden").asBoolean()).isTrue();
        }
        for (Browser viewer : List.of(buyer, seller)) {
            var row = viewer.get(board).data().at("/items/0");
            assertThat(row.path("question").asText()).isEqualTo("세탁 방법이 궁금해요");
            assertThat(row.path("answer").asText()).isEqualTo("손세탁하세요.");
            assertThat(row.has("memberId")).isFalse();
        }
        assertThat(
                        buyer.post(
                                        "/api/auth/me/withdrawal",
                                        Map.of("password", "only-for-this-test"))
                                .status())
                .isEqualTo(200);
        assertThat(guest.get(board).data().path("items")).isEmpty();
        assertThat(seller.get(INBOX + "?answered=true").data().path("items")).isEmpty();
    }

    @Test
    @DisplayName("T-354-11 다른 상품 옵션과 개인정보, 중지 상품은 거절한다")
    void onlyPublishedAndCorrectOption() {
        var wrong = fixtures.product(product.companyId(), 22000, 5);
        assertThat(
                        buyer.post(
                                        board,
                                        Map.of(
                                                "requestId",
                                                UUID.randomUUID(),
                                                "optionId",
                                                wrong.optionId(),
                                                "question",
                                                "얼마인가요?"))
                                .status())
                .isEqualTo(404);
        assertThat(
                        buyer.post(
                                        board,
                                        Map.of(
                                                "requestId",
                                                UUID.randomUUID(),
                                                "question",
                                                "제 메일은 test@example.invalid"))
                                .status())
                .isEqualTo(400);
        long id = ask(buyer, product, true);
        assertThat(answer(seller, "전화 010-0000-0000", id)).isEqualTo(400);
        jdbc.sql("UPDATE products SET review_held=true WHERE id=?").param(product.id()).update();
        assertThat(
                        buyer.post(
                                        board,
                                        Map.of(
                                                "requestId",
                                                UUID.randomUUID(),
                                                "question",
                                                "재입고 되나요?"))
                                .status())
                .isEqualTo(404);
        assertThat(Browser.visit(port).get(board).data().path("items")).isEmpty();
    }

    @Test
    @DisplayName("T-374-6 같은 상품과 옵션의 공개 글만 함께 답하며 다른 건이 섞이면 모두 되돌린다")
    void scopeAndRollback() {
        Browser b = Browser.as(port, fixtures.member(Role.BUYER));
        long first = ask(buyer, product, true);
        long second = ask(b, product, true);
        long secret = ask(b, product, false);
        long other = ask(b, fixtures.product(product.companyId(), 24000, 3), true);
        long differentOption =
                buyer.post(
                                board,
                                Map.of(
                                        "requestId",
                                        UUID.randomUUID(),
                                        "question",
                                        "물세탁 되나요?",
                                        "isPublic",
                                        true))
                        .data()
                        .path("id")
                        .asLong();
        for (long bad : List.of(first, secret, other, differentOption)) {
            assertThat(answer(seller, "답변", first, bad)).isEqualTo(400);
        }
        assertThat(answer(seller, "울 코스를 쓰세요.", first, second)).isEqualTo(200);
        assertThat(answer(seller, "다른 내용", other, first)).isEqualTo(400);
        long third = ask(buyer, product, true);
        assertThat(answer(seller, "다른 내용", third, first)).isEqualTo(409);
        assertThat(buyer.get(MINE + "/" + third).data().path("answer").isNull()).isTrue();
        assertThat(Browser.visit(port).get(board).data().at("/items/0/question").asText())
                .isEqualTo("물세탁 되나요?");
        checkReply(buyer, first);
        checkReply(b, second);
    }

    private static void checkReply(Browser who, long id) {
        assertThat(who.get(MINE + "/" + id).data().path("answer").asText()).isEqualTo("울 코스를 쓰세요.");
        var alerts = who.get("/api/notifications").data().get("notifications");
        assertThat(alerts).hasSize(1);
        assertThat(alerts.at("/0/targetId").asLong()).isEqualTo(id);
        assertThat(alerts.at("/0/kind").asText()).isEqualTo("PRODUCT_INQUIRY_ANSWERED");
        assertThat(alerts.toString()).doesNotContain("물세탁", "울 코스");
    }

    @Test
    @DisplayName("T-374-6 동시에 답해도 한 건과 한 알림만 남는다")
    void concurrentAnswer() throws Exception {
        long id = ask(buyer, product, false);
        var both = new CountDownLatch(2);
        Browser second = Browser.as(port, product.companyId());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks =
                    List.<Callable<Integer>>of(
                            () -> {
                                both.countDown();
                                both.await();
                                return answer(seller, "울 코스를 쓰세요.", id);
                            },
                            () -> {
                                both.countDown();
                                both.await();
                                return answer(second, "울 코스를 쓰세요.", id);
                            });
            var results = pool.invokeAll(tasks);
            assertThat(List.of(results.get(0).get(), results.get(1).get()))
                    .containsExactlyInAnyOrder(200, 409);
        }
        checkReply(buyer, id);
    }
}
