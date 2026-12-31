package com.tcomuse.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 시험에서 토스 대신 답하는 서버. 승인, 조회, 환불을 토스 문서대로 하고, 답이 사라지는 것 같은 사고를 일부러 낸다. 시험은 진짜 토스를 부르지 않는다.
 *
 * <p>같은 {@code Idempotency-Key}로 다시 오면 토스처럼 처음의 답을 준다.
 */
public final class FakeToss {

    public static final String CLIENT_KEY = "test_ck_fake";
    public static final String SECRET_KEY = "test_sk_fake";

    /** 다음 요청 하나에 일어날 일. */
    public enum Accident {
        /** 카드사가 거절한다. */
        REJECTED,
        /** 카드사가 거절했는데, {@link #answerNow}를 부를 때까지 답이 오지 않는다. */
        REJECTED_LATE,
        /** 처리했는데 {@link #answerNow}를 부를 때까지 답이 오지 않는다. */
        ANSWER_LATE,
        /** 처리했는데 답이 우리 서버에 닿지 않는다. */
        ANSWER_LOST,
        /** 요청이 토스에 닿지 않는다. */
        REQUEST_LOST,
        /** 처리하지 못하고 500을 준다. */
        BROKEN,
        /** 다음 요청이 아니라 다음 취소 요청에 500을 준다. */
        CANCEL_BROKEN,
        /** 우리 키가 틀렸다며 401을 준다. */
        KEY_REFUSED
    }

    private record Answer(int status, Object body) {}

    private static final class Payment {
        private final String orderId;
        private final int amount;
        private final List<Integer> refunds = new ArrayList<>();
        private volatile String status = "IN_PROGRESS";
        private Accident next;
        private Answer refusal;
        private String method = "카드";
        private volatile int cancelRequests;
        private final CountDownLatch held = new CountDownLatch(1);

        private Payment(String orderId, int amount) {
            this.orderId = orderId;
            this.amount = amount;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, Payment> PAYMENTS = new ConcurrentHashMap<>();
    private static final Map<String, Answer> ANSWERED = new ConcurrentHashMap<>();
    private static final HttpServer SERVER = start();

    private FakeToss() {}

    public static String url() {
        return "http://localhost:" + SERVER.getAddress().getPort();
    }

    /** 손님이 토스 창에서 카드를 확인한다. 돈은 아직 나가지 않는다. 화면이 돌려받는 결제 번호를 준다. */
    public static String authenticate(String tossOrderId, int amount) {
        String paymentKey = "fake_" + UUID.randomUUID();
        PAYMENTS.put(paymentKey, new Payment(tossOrderId, amount));
        return paymentKey;
    }

    /** 카드가 아닌 수단으로 확인한다. '간편결제' 말고는 화면을 고쳐야 고를 수 있다. */
    public static String authenticateWith(String method, String tossOrderId, int amount) {
        String paymentKey = authenticate(tossOrderId, amount);
        PAYMENTS.get(paymentKey).method = method;
        return paymentKey;
    }

    /** 가상계좌로 확인한다. 승인해도 {@link #deposit}을 부를 때까지 돈이 들어오지 않는다. */
    public static String authenticateDeposit(String tossOrderId, int amount) {
        return authenticateWith("가상계좌", tossOrderId, amount);
    }

    /** 손님이 가상계좌에 돈을 넣는다. */
    public static void deposit(String paymentKey) {
        PAYMENTS.get(paymentKey).status = "DONE";
    }

    /** 우리가 모르는 다른 주문에서 이미 돈이 나간 결제의 번호. */
    public static String paidElsewhere(int amount) {
        String paymentKey = authenticate(UUID.randomUUID().toString(), amount);
        PAYMENTS.get(paymentKey).status = "DONE";
        return paymentKey;
    }

    public static void next(String paymentKey, Accident accident) {
        Payment payment = PAYMENTS.get(paymentKey);
        synchronized (payment) {
            payment.next = accident;
        }
    }

    /** 다음 요청 하나를 처리하지 않고 이렇게 답한다. {@code message}는 {@code null}일 수 있다. */
    public static void refuse(String paymentKey, int status, String code, String message) {
        Payment payment = PAYMENTS.get(paymentKey);
        synchronized (payment) {
            payment.refusal = error(status, code, message);
        }
    }

    /** 우리 서버를 거치지 않고 토스의 관리 화면에서 돌려준다. */
    public static void refundElsewhere(String paymentKey, int amount) {
        Payment payment = PAYMENTS.get(paymentKey);
        synchronized (payment) {
            giveBack(payment, amount);
        }
    }

    /** 확인만 하고 승인하지 않은 채 시간이 지났다. */
    public static void expire(String paymentKey) {
        PAYMENTS.get(paymentKey).status = "EXPIRED";
    }

    public static String status(String paymentKey) {
        return PAYMENTS.get(paymentKey).status;
    }

    /** 이 결제를 취소해 달라는 요청이 몇 번 왔는지. */
    public static int cancelRequests(String paymentKey) {
        return PAYMENTS.get(paymentKey).cancelRequests;
    }

    /** 붙들고 있던 답을 보낸다. */
    public static void answerNow(String paymentKey) {
        PAYMENTS.get(paymentKey).held.countDown();
    }

    public static boolean isRejected(String paymentKey) {
        return PAYMENTS.get(paymentKey).status.equals("ABORTED");
    }

    /** 이 주문 번호로 돈이 나간 결제의 수. */
    public static long paidCount(String tossOrderId) {
        return PAYMENTS.values().stream()
                .filter(payment -> payment.orderId.equals(tossOrderId))
                .filter(payment -> !payment.status.equals("IN_PROGRESS"))
                .filter(payment -> !payment.status.equals("ABORTED"))
                .count();
    }

    /** 돌려준 금액들. */
    public static List<Integer> refunds(String paymentKey) {
        return List.copyOf(PAYMENTS.get(paymentKey).refunds);
    }

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/v1/payments/", FakeToss::handle);
            server.setExecutor(
                    Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            byte[] sent = exchange.getRequestBody().readAllBytes();
            JsonNode body = sent.length == 0 ? JSON.createObjectNode() : JSON.readTree(sent);
            String path = exchange.getRequestURI().getPath().substring("/v1/payments/".length());
            boolean confirming = path.equals("confirm");
            String key = confirming ? body.path("paymentKey").asText() : path.split("/")[0];
            Payment payment = PAYMENTS.get(key);
            if (!basicAuth().equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                send(exchange, error(401, "UNAUTHORIZED_KEY", "인증되지 않은 시크릿 키입니다."));
                return;
            }
            if (payment == null) {
                send(exchange, error(404, "NOT_FOUND_PAYMENT", "존재하지 않는 결제 정보 입니다."));
                return;
            }
            Accident accident;
            Answer answer;
            synchronized (payment) {
                boolean canceling = path.endsWith("/cancel");
                if (canceling) {
                    payment.cancelRequests++;
                }
                accident = payment.next;
                if (accident == Accident.CANCEL_BROKEN && !canceling) {
                    accident = null;
                } else {
                    payment.next = null;
                }
                if (accident == Accident.REQUEST_LOST) {
                    return;
                }
                if (payment.refusal != null) {
                    answer = payment.refusal;
                    payment.refusal = null;
                } else if (accident == Accident.BROKEN || accident == Accident.CANCEL_BROKEN) {
                    answer =
                            error(
                                    500,
                                    "FAILED_INTERNAL_SYSTEM_PROCESSING",
                                    "내부 시스템 처리 작업이 실패했습니다.");
                } else if (accident == Accident.KEY_REFUSED) {
                    answer = error(401, "UNAUTHORIZED_KEY", "인증되지 않은 시크릿 키입니다.");
                } else if (exchange.getRequestMethod().equals("GET")) {
                    answer = found(payment);
                } else {
                    Accident now = accident;
                    answer =
                            ANSWERED.computeIfAbsent(
                                    path + exchange.getRequestHeaders().getFirst("Idempotency-Key"),
                                    first ->
                                            confirming
                                                    ? confirm(payment, body, now)
                                                    : refund(payment, body));
                }
            }
            if (accident == Accident.REJECTED_LATE || accident == Accident.ANSWER_LATE) {
                payment.held.await(30, TimeUnit.SECONDS);
            }
            if (accident != Accident.ANSWER_LOST) {
                send(exchange, answer);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Answer confirm(Payment payment, JsonNode body, Accident accident) {
        if (!payment.orderId.equals(body.path("orderId").asText())
                || payment.amount != body.path("amount").asInt()) {
            return error(400, "INVALID_REQUEST", "잘못된 요청입니다.");
        }
        if (!payment.status.equals("IN_PROGRESS")) {
            return error(400, "ALREADY_PROCESSED_PAYMENT", "이미 처리된 결제 입니다.");
        }
        if (accident == Accident.REJECTED || accident == Accident.REJECTED_LATE) {
            payment.status = "ABORTED";
            return error(403, "REJECT_CARD_PAYMENT", "한도초과 혹은 잔액부족으로 결제에 실패했습니다.");
        }
        payment.status = payment.method.equals("가상계좌") ? "WAITING_FOR_DEPOSIT" : "DONE";
        return found(payment);
    }

    private static Answer refund(Payment payment, JsonNode body) {
        if (payment.status.equals("CANCELED")) {
            return error(400, "ALREADY_CANCELED_PAYMENT", "이미 취소된 결제 입니다.");
        }
        if (payment.method.equals("가상계좌")
                && payment.status.equals("DONE")
                && body.path("refundReceiveAccount").isMissingNode()) {
            return error(400, "INVALID_REQUEST", "잘못된 요청입니다.");
        }
        int left = leftOf(payment);
        int amount = body.path("cancelAmount").asInt(left);
        if (body.path("cancelReason").asText().isBlank() || amount <= 0 || amount > left) {
            return error(403, "NOT_CANCELABLE_AMOUNT", "취소 할 수 없는 금액 입니다.");
        }
        giveBack(payment, amount);
        return found(payment);
    }

    private static void giveBack(Payment payment, int amount) {
        payment.refunds.add(amount);
        payment.status = leftOf(payment) == 0 ? "CANCELED" : "PARTIAL_CANCELED";
    }

    private static int leftOf(Payment payment) {
        return payment.amount - payment.refunds.stream().mapToInt(Integer::intValue).sum();
    }

    private static Answer found(Payment payment) {
        Map<String, Object> body = new HashMap<>();
        body.put("orderId", payment.orderId);
        body.put("totalAmount", payment.amount);
        body.put("balanceAmount", leftOf(payment));
        body.put("status", payment.status);
        // 진짜 토스도 승인하기 전과 시간이 지난 것에는 수단을 비워 준다.
        boolean isApproved = !Set.of("IN_PROGRESS", "EXPIRED", "ABORTED").contains(payment.status);
        body.put("method", isApproved ? payment.method : null);
        return new Answer(200, body);
    }

    private static Answer error(int status, String code, String message) {
        Map<String, String> body = new HashMap<>();
        body.put("code", code);
        body.put("message", message);
        return new Answer(status, body);
    }

    private static void send(HttpExchange exchange, Answer answer) throws IOException {
        byte[] body = JSON.writeValueAsBytes(answer.body());
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(answer.status(), body.length);
        exchange.getResponseBody().write(body);
    }

    private static String basicAuth() {
        return "Basic "
                + Base64.getEncoder()
                        .encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));
    }
}
