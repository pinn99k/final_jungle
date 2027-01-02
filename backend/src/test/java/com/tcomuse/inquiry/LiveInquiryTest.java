package com.tcomuse.inquiry;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.Fixtures.Product;
import com.tcomuse.support.IntegrationTest;
import com.tcomuse.support.LiveSocket;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class LiveInquiryTest {
    @LocalServerPort int port;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;

    private Product product;
    private Browser buyer;
    private Browser seller;
    private long broadcast;
    private String board;
    private String chat;
    private String recent;
    private String inbox;

    @BeforeEach
    void start() {
        product = fixtures.product(12000, 5);
        buyer = Browser.as(port, fixtures.member(Role.BUYER));
        seller = Browser.as(port, product.companyId());
        broadcast = live(product);
        board = "/api/products/" + product.id() + "/inquiries";
        chat = "/pub/broadcasts/" + broadcast + "/chat";
        recent = "/api/broadcasts/" + broadcast + "/chats";
        inbox = "/api/seller/inquiries?broadcastId=" + broadcast;
    }

    private long live(Product p) {
        return fixtures.liveBroadcast(Instant.now().minusSeconds(60), p).getId();
    }

    private static Map<String, Object> message(UUID clientId, long product) {
        return Map.of(
                "clientId",
                clientId,
                "body",
                "건조기 사용 가능한가요?",
                "question",
                true,
                "questionProductId",
                product);
    }

    private int answer(Browser company, long id) {
        return company.post(
                        "/api/seller/inquiries/answers",
                        Map.of("inquiryIds", List.of(id), "answer", "자연 건조하세요."))
                .status();
    }

    private JsonNode questions(Browser who) {
        var list = who.get(inbox);
        assertThat(list.status()).isEqualTo(200);
        return list.data().path("items");
    }

    private void checkNotice(long id) {
        assertThat(buyer.get("/api/inquiries/" + id).data().path("answer").asText())
                .isEqualTo("자연 건조하세요.");
        var alerts = buyer.get("/api/notifications").data().path("notifications");
        assertThat(alerts).hasSize(1);
        assertThat(alerts.at("/0/targetId").asLong()).isEqualTo(id);
    }

    @Test
    @DisplayName("T-374-8 같은 채팅 질문을 다시 보내도 한 번만 접수하고, 채팅이 지워져도 일반 문의로 노출되지 않는다")
    void retriesAndRetention() {
        LiveSocket writer = buyer.connect();
        var notices = writer.listenNotices();
        var audience = Browser.visit(port).connect().listenBroadcast(broadcast);
        var request = message(UUID.randomUUID(), product.id());
        writer.send(chat, request);
        writer.send(chat, request);
        for (int i = 0; i < 2; i++) {
            var receipt = LiveSocket.next(notices);
            assertThat(receipt.path("type").asText()).isEqualTo("CHAT_ACCEPTED");
            assertThat(receipt.at("/data/chat/questionProductId").asLong()).isEqualTo(product.id());
        }
        var sent = LiveSocket.next(audience).at("/data/chats");
        assertThat(sent).hasSize(1);
        assertThat(sent.at("/0/questionProductId").asLong()).isEqualTo(product.id());
        assertThat(buyer.get(recent).data()).hasSize(1);
        assertThat(buyer.get(recent).data().at("/0/questionProductId").asLong())
                .isEqualTo(product.id());
        var rows = questions(seller);
        assertThat(rows).hasSize(1);
        assertThat(rows.at("/0/source").asText()).isEqualTo("LIVE_CHAT");
        assertThat(rows.at("/0/broadcastId").asLong()).isEqualTo(broadcast);
        assertThat(buyer.get(board).data().path("items")).isEmpty();
        long id = rows.at("/0/id").asLong();
        assertThat(answer(seller, id)).isEqualTo(200);
        var event = LiveSocket.next(audience);
        assertThat(event.path("type").asText()).isEqualTo("LIVE_QUESTION_ANSWERED");
        assertThat(event.at("/data/question").asText()).isEqualTo(request.get("body"));
        assertThat(event.at("/data/answer").asText()).isEqualTo("자연 건조하세요.");
        assertThat(event.at("/data/afterChatId").asLong()).isEqualTo(sent.at("/0/id").asLong());
        assertThat(event.path("data").has("memberId")).isFalse();
        jdbc.sql("DELETE FROM chat_messages WHERE broadcast_id=:id")
                .param("id", broadcast)
                .update();
        assertThat(seller.get(board).data().path("items")).isEmpty();
        assertThat(Browser.visit(port).get(board).data().path("items")).isEmpty();
        assertThat(buyer.get("/api/inquiries").data().path("items")).hasSize(1);
        checkNotice(id);
    }

    @Test
    @DisplayName("T-374-8 일반 글은 질문으로 바꿀 수 없고 상품 누락·다른 방송 상품·기업 작성은 둘 다 저장되지 않는다")
    void rejectInvalid() {
        var wrong = fixtures.product(product.companyId(), 14000, 8);
        LiveSocket writer = buyer.connect();
        var notices = writer.listenNotices();
        writer.send(
                chat,
                Map.of(
                        "clientId",
                        UUID.randomUUID(),
                        "body",
                        "세탁\0문의",
                        "question",
                        true,
                        "questionProductId",
                        product.id()));
        assertThat(LiveSocket.next(notices).at("/data/code").asText())
                .isEqualTo("VALIDATION_ERROR");
        writer.send(chat, message(UUID.randomUUID(), wrong.id()));
        assertThat(LiveSocket.next(notices).at("/data/code").asText()).isEqualTo("NOT_FOUND");
        writer.send(chat, Map.of("clientId", UUID.randomUUID(), "body", "세탁은요?", "question", true));
        assertThat(LiveSocket.next(notices).at("/data/code").asText())
                .isEqualTo("VALIDATION_ERROR");
        var company = seller.connect();
        var denials = company.listenNotices();
        company.send(chat, message(UUID.randomUUID(), product.id()));
        assertThat(LiveSocket.next(denials).path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(buyer.get(recent).data()).isEmpty();
        UUID id = UUID.randomUUID();
        writer.send(chat, Map.of("clientId", id, "body", "좋아요"));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_ACCEPTED");
        writer.send(chat, message(id, product.id()));
        assertThat(LiveSocket.next(notices).path("type").asText()).isEqualTo("CHAT_REJECTED");
        assertThat(buyer.get(recent).data()).hasSize(1);
        assertThat(questions(seller)).isEmpty();
    }

    @Test
    @DisplayName("T-374-8 이미 쓴 문의 번호와 충돌하면 저장 중인 채팅도 되돌린다")
    void rollback() {
        UUID id = UUID.randomUUID();
        assertThat(buyer.post(board, Map.of("requestId", id, "question", "개인 문의")).status())
                .isEqualTo(200);
        LiveSocket writer = buyer.connect();
        var notices = writer.listenNotices();
        writer.send(chat, message(id, product.id()));
        assertThat(LiveSocket.next(notices).at("/data/code").asText())
                .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(buyer.get(recent).data()).isEmpty();
        assertThat(questions(seller)).isEmpty();
        assertThat(buyer.get("/api/inquiries").data().path("items")).hasSize(1);
    }

    @Test
    @DisplayName("T-374-9 공개 AI 이관과 비공개를 구별하고 같은 판매자의 다른 방송과도 섞이지 않는다")
    void aiAndPrivacy() throws Exception {
        long other = live(product);
        var audience = Browser.visit(port).connect().listenBroadcast(broadcast);
        var privateEntry =
                buyer.post(
                        board,
                        Map.of(
                                "requestId",
                                UUID.randomUUID(),
                                "question",
                                "비밀 내용",
                                "isPublic",
                                false));
        assertThat(privateEntry.status()).isEqualTo(200);
        assertThat(
                        buyer.post(
                                        board,
                                        Map.of(
                                                "requestId",
                                                UUID.randomUUID(),
                                                "question",
                                                "비공개",
                                                "broadcastId",
                                                broadcast,
                                                "isPublic",
                                                false))
                                .status())
                .isEqualTo(400);
        assertThat(answer(seller, privateEntry.data().path("id").asLong())).isEqualTo(200);
        var sent =
                buyer.post(
                        board,
                        Map.of(
                                "requestId",
                                UUID.randomUUID(),
                                "question",
                                "공개 이관",
                                "broadcastId",
                                broadcast,
                                "isPublic",
                                true));
        assertThat(sent.status()).isEqualTo(200);
        long id = sent.data().path("id").asLong();
        assertThat(questions(seller)).hasSize(1);
        assertThat(questions(seller).at("/0/source").asText()).isEqualTo("LIVE_AI");
        assertThat(seller.get("/api/seller/inquiries?broadcastId=" + other).data().path("items"))
                .isEmpty();
        var stranger = Browser.as(port, fixtures.member(Role.COMPANY));
        assertThat(questions(stranger)).isEmpty();
        assertThat(answer(stranger, id)).isEqualTo(404);
        assertThat(buyer.get(inbox).status()).isEqualTo(403);
        assertThat(seller.get(board).data().path("items")).hasSize(1);
        assertThat(Browser.visit(port).get(board).data().at("/items/0/hidden").asBoolean())
                .isTrue();
        assertThat(answer(seller, id)).isEqualTo(200);
        assertThat(LiveSocket.next(audience).at("/data/question").asText()).isEqualTo("공개 이관");
        assertThat(audience.poll(250, TimeUnit.MILLISECONDS)).isNull();
        assertThat(buyer.get(recent).data()).isEmpty();
    }

    @Test
    @DisplayName("T-374-9 라이브로 공개할 AI 질문과 답변은 채팅 금칙어 검사를 거친다")
    void filterLiveText() throws Exception {
        var audience = Browser.visit(port).connect().listenBroadcast(broadcast);
        var blocked =
                buyer.post(
                        board,
                        Map.of(
                                "requestId",
                                UUID.randomUUID(),
                                "question",
                                "시발",
                                "broadcastId",
                                broadcast,
                                "isPublic",
                                true));
        assertThat(blocked.status()).isEqualTo(400);
        assertThat(questions(seller)).isEmpty();
        var sent =
                buyer.post(
                        board,
                        Map.of(
                                "requestId",
                                UUID.randomUUID(),
                                "question",
                                "어떤 세제를 쓰나요?",
                                "broadcastId",
                                broadcast,
                                "isPublic",
                                true));
        long id = sent.data().path("id").asLong();
        assertThat(
                        seller.post(
                                        "/api/seller/inquiries/answers",
                                        Map.of("inquiryIds", List.of(id), "answer", "시발"))
                                .status())
                .isEqualTo(400);
        assertThat(questions(seller)).hasSize(1);
        assertThat(buyer.get("/api/notifications").data().path("notifications")).isEmpty();
        assertThat(audience.poll(250, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    @DisplayName("T-374-9 종료 뒤 두 창의 동시 답변은 내 문의와 알림에 한 번만 남고 채팅은 닫힌다")
    void afterEnd() throws Exception {
        var sent =
                buyer.post(
                        board,
                        Map.of(
                                "requestId",
                                UUID.randomUUID(),
                                "question",
                                "건조기 사용",
                                "broadcastId",
                                broadcast,
                                "isPublic",
                                true));
        long id = sent.data().path("id").asLong();
        var audience = Browser.visit(port).connect().listenBroadcast(broadcast);
        jdbc.sql(
                        "UPDATE broadcasts SET status='ENDED', ended_at=now(), end_reason='HOST' WHERE id=:id")
                .param("id", broadcast)
                .update();
        var second = Browser.as(port, product.companyId());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks =
                    List.<Callable<Integer>>of(() -> answer(seller, id), () -> answer(second, id));
            var result = pool.invokeAll(tasks);
            assertThat(List.of(result.getFirst().get(), result.getLast().get()))
                    .containsExactlyInAnyOrder(200, 409);
        }
        checkNotice(id);
        assertThat(audience.poll(300, TimeUnit.MILLISECONDS)).isNull();
        assertThat(
                        buyer.post(
                                        board,
                                        Map.of(
                                                "requestId",
                                                UUID.randomUUID(),
                                                "question",
                                                "끝난 뒤",
                                                "broadcastId",
                                                broadcast,
                                                "isPublic",
                                                true))
                                .status())
                .isEqualTo(404);
    }
}
