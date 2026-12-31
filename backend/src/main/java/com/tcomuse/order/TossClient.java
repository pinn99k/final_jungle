package com.tcomuse.order;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.order.PaymentStore.Refund;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** 토스에 승인, 조회, 환불을 부탁한다. 답을 못 받으면 실패가 아니라 모르는 것({@link Outcome#UNKNOWN})이다. */
@Component
@EnableConfigurationProperties(TossProperties.class)
class TossClient {

    private static final Logger log = LoggerFactory.getLogger(TossClient.class);

    /** 4xx이지만 잠시 뒤에 다시 부탁하면 되는 답. 무엇도 정해지지 않았다. */
    private static final Set<String> TEMPORARY =
            Set.of(
                    "PROVIDER_ERROR",
                    "FORBIDDEN_CONSECUTIVE_REQUEST",
                    "FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING",
                    "SENDING_REQUEST_FAILED",
                    "ALREADY_PROCESSING_REQUEST",
                    "IDEMPOTENT_REQUEST_PROCESSING");

    /** 4xx이지만 앞서 보낸 요청이 승인됐을 수 있는 답. 결제를 찾아봐야 안다. */
    private static final Set<String> MAYBE_PAID =
            Set.of(
                    "ALREADY_PROCESSED_PAYMENT",
                    "ALREADY_COMPLETED_PAYMENT",
                    "DUPLICATED_REQUEST",
                    "DUPLICATED_ORDER_ID");

    /** 서버에 넣은 키가 잘못됐다는 답. 손님의 카드와 상관없다. */
    private static final Set<String> WRONG_KEY = Set.of("UNAUTHORIZED_KEY", "INVALID_API_KEY");

    /**
     * 카드 창에서 고를 수 있는 것. 카카오페이 같은 것은 카드로 내도 '간편결제'로 온다. 화면을 고치면 다른 수단으로도 창을 열 수 있어, 승인된 뒤에 여기서 가린다.
     */
    private static final Set<String> ALLOWED_METHODS = Set.of("카드", "간편결제");

    enum Outcome {
        PAID,
        /** 돈이 나가지 않은 것을 안다. */
        REJECTED,
        /** 돈이 나갔는지 모른다. */
        UNKNOWN
    }

    /** {@code reason}은 거절된 까닭이고, 손님에게 보여 준다. */
    record Result(Outcome outcome, String reason) {}

    enum RefundOutcome {
        DONE,
        /** 아직 돌려주지 못했다. 다시 부탁하면 될 수 있다. */
        RETRY,
        /** 토스가 돌려줄 수 없다고 했다. 다시 부탁해도 같다. */
        REFUSED
    }

    /** {@code reason}은 돌려주지 못한 까닭이고, 운영자가 본다. */
    record RefundResult(RefundOutcome outcome, String reason) {}

    /** 쓸 수 있는 키가 없으면 {@code null}이다. 잘못 넣은 키가 어떤 요청에도 실려 나가지 않는다. */
    private final RestClient http;

    private final ObjectMapper json;
    private final String clientKey;

    TossClient(TossProperties toss, ObjectMapper json) {
        this.json = json;
        if (!toss.areTestKeys()) {
            log.error(
                    toss.isEmpty()
                            ? "토스 키가 없어 주문을 받지 않는다. TOSS_CLIENT_KEY와 TOSS_SECRET_KEY를 넣어야 한다."
                            : "토스 키가 'API 개별 연동 키'의 테스트 키가 아니라 주문을 받지 않는다. test_ck_와 test_sk_로 시작하고 빈칸이 없어야 한다.");
            this.http = null;
            this.clientKey = null;
            return;
        }
        JdkClientHttpRequestFactory requests =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(toss.readTimeout());
        this.http =
                RestClient.builder()
                        .baseUrl(toss.url())
                        .requestFactory(requests)
                        .defaultHeaders(headers -> headers.setBasicAuth(toss.secretKey(), ""))
                        .build();
        this.clientKey = toss.clientKey();
    }

    boolean isReady() {
        return http != null;
    }

    /** 화면이 결제창을 여는 데 쓰는 공개된 키. */
    String clientKey() {
        if (!isReady()) {
            throw new IllegalStateException("토스의 테스트 키가 없다.");
        }
        return clientKey;
    }

    /** 이때 돈이 나간다. 같은 결제를 다시 부탁해도 한 번만 나간다. */
    Result confirm(Payment payment) {
        return ask(
                payment,
                code -> !MAYBE_PAID.contains(code),
                () ->
                        http.post()
                                .uri("/v1/payments/confirm")
                                .header("Idempotency-Key", payment.tossOrderId().toString())
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(
                                        Map.of(
                                                "paymentKey", payment.paymentKey(),
                                                "orderId", payment.tossOrderId(),
                                                "amount", payment.amount()))
                                .retrieve()
                                .body(JsonNode.class));
    }

    /**
     * 승인을 부탁했는데 답을 못 받은 결제가 어떻게 됐는지. 부탁이 닿지 않았으면 한 번 더 부탁한다.
     *
     * @param beforeConfirm 다시 부탁하기 직전에 부른다. 두 번 기다리면 오래 걸려, 그사이 다른 쪽이 또 묻지 않게 한다
     */
    Result findOut(Payment payment, Runnable beforeConfirm) {
        Result found =
                ask(
                        payment,
                        // 키가 틀렸다는 답 같은 것으로 끝내면, 돈이 나갔는데 결제되지 않았다고 적는다.
                        "NOT_FOUND_PAYMENT"::equals,
                        () -> find(payment.paymentKey()));
        if (found.outcome() != Outcome.UNKNOWN || !"IN_PROGRESS".equals(found.reason())) {
            return found;
        }
        beforeConfirm.run();
        return confirm(payment);
    }

    /** 취소한 만큼 돌려준다. 같은 번호로 다시 부탁해도 한 번만 돌려준다. */
    RefundResult refund(Refund refund) {
        if (!isReady()) {
            return new RefundResult(RefundOutcome.RETRY, "토스의 테스트 키가 없음");
        }
        try {
            cancel(
                    refund.paymentKey(),
                    refund.requestId().toString(),
                    Map.of("cancelReason", "고객이 주문을 취소함", "cancelAmount", refund.amount()));
            return new RefundResult(RefundOutcome.DONE, "");
        } catch (RestClientException e) {
            log.error("환불하지 못함: requestId={}, {}", refund.requestId(), describe(e));
            // 키가 틀렸다는 답으로 끝내면, 키를 고친 뒤에도 돌려주지 않는다.
            return isRefusal(e) && !WRONG_KEY.contains(codeOf(e))
                    ? afterRefusal(refund, describe(e))
                    : new RefundResult(RefundOutcome.RETRY, describe(e));
        }
    }

    /** 돌려줄 수 없다는 답이 왔다. 이미 돌려줘서 그런 것일 수 있어 결제를 찾아본다. */
    private RefundResult afterRefusal(Refund refund, String reason) {
        try {
            JsonNode found = find(refund.paymentKey());
            boolean returned =
                    found != null
                            && (found.path("status").asText().equals("CANCELED")
                                    || found.path("balanceAmount").asInt(-1)
                                            == refund.leftAmount());
            return new RefundResult(
                    returned ? RefundOutcome.DONE : RefundOutcome.REFUSED, returned ? "" : reason);
        } catch (RestClientException e) {
            log.error("환불됐는지 찾아보지 못함: requestId={}, {}", refund.requestId(), describe(e));
            return new RefundResult(
                    isRefusal(e) && !WRONG_KEY.contains(codeOf(e))
                            ? RefundOutcome.REFUSED
                            : RefundOutcome.RETRY,
                    reason);
        }
    }

    private JsonNode find(String paymentKey) {
        return http.get().uri("/v1/payments/{key}", paymentKey).retrieve().body(JsonNode.class);
    }

    private void cancel(String paymentKey, String idempotencyKey, Map<String, Object> body) {
        http.post()
                .uri("/v1/payments/{key}/cancel", paymentKey)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    private interface Request {
        JsonNode send();
    }

    /** {@code isUnpaid}는 토스의 오류 코드를 보고, 돈이 나가지 않은 것이 확실한지 정한다. */
    private Result ask(Payment payment, Predicate<String> isUnpaid, Request request) {
        if (!isReady()) {
            return new Result(Outcome.UNKNOWN, "");
        }
        try {
            return read(payment, request.send());
        } catch (RestClientResponseException e) {
            String code = codeOf(e);
            boolean rejected = isRefusal(e) && isUnpaid.test(code);
            log.warn(
                    "토스가 승인하지 않음: orderId={}, {}, 거절={}", payment.orderId(), describe(e), rejected);
            if (WRONG_KEY.contains(code)) {
                log.error("토스가 우리 키를 받지 않는다. TOSS_SECRET_KEY를 확인해야 한다.");
            }
            return rejected
                    ? new Result(Outcome.REJECTED, reasonFor(code, bodyOf(e)))
                    : new Result(Outcome.UNKNOWN, code);
        } catch (RestClientException e) {
            log.error("토스의 답을 받지 못함: orderId={}, {}", payment.orderId(), describe(e));
            return new Result(Outcome.UNKNOWN, "");
        }
    }

    /** 결제 번호는 화면이 보낸 것이다. 전에 산 다른 결제의 번호를 보내도 산 것이 되지 않게, 우리 주문의 결제인지 본다. */
    private Result read(Payment payment, JsonNode found) {
        if (found == null) {
            return new Result(Outcome.UNKNOWN, "");
        }
        if (!payment.tossOrderId().toString().equals(found.path("orderId").asText())
                || payment.amount() != found.path("totalAmount").asInt()) {
            log.error("다른 주문의 결제 번호를 보냄: orderId={}", payment.orderId());
            return new Result(Outcome.REJECTED, "이 주문의 결제가 아닙니다.");
        }
        String status = found.path("status").asText();
        return switch (status) {
            case "DONE" ->
                    ALLOWED_METHODS.contains(found.path("method").asText())
                            ? new Result(Outcome.PAID, "")
                            : refuseMethod(payment, found);
            case "ABORTED", "CANCELED" -> new Result(Outcome.REJECTED, "결제가 승인되지 않았습니다.");
            case "EXPIRED" -> new Result(Outcome.REJECTED, "결제 시간이 지났습니다.");
            case "WAITING_FOR_DEPOSIT" -> refuseMethod(payment, found);
            case "PARTIAL_CANCELED" -> {
                log.error("산 것으로 적기 전에 일부가 환불된 결제다. 사람이 봐야 한다: orderId={}", payment.orderId());
                yield new Result(Outcome.UNKNOWN, status);
            }
            default -> new Result(Outcome.UNKNOWN, status);
        };
    }

    /**
     * 받지 않는 수단으로 승인됐다. 토스에서 취소한 뒤에만 끝낸다. 취소하지 못한 채 끝내면 받은 돈을 돌려주지 않거나, 재고를 푼 뒤에 가상계좌로 돈이 들어올 수 있다.
     * 이미 입금된 가상계좌는 돌려받을 계좌를 알아야 해서 여기서 취소되지 않는다. 사람이 토스의 관리 화면에서 돌려주면 끝난다.
     */
    private Result refuseMethod(Payment payment, JsonNode found) {
        String status = found.path("status").asText();
        String method = found.path("method").asText();
        try {
            cancel(
                    payment.paymentKey(),
                    // 입금 전에 못 한 취소의 답이 입금된 뒤에 부탁한 취소에 다시 오지 않게 한다.
                    "reject-" + status + "-" + payment.tossOrderId(),
                    Map.of("cancelReason", "지원하지 않는 결제 수단"));
        } catch (RestClientException e) {
            if (!codeOf(e).equals("ALREADY_CANCELED_PAYMENT")) {
                log.error(
                        "받지 않는 수단의 결제를 취소하지 못함. 이어지면 사람이 토스에서 돌려줘야 한다: orderId={}, {}, {}, {}",
                        payment.orderId(),
                        method,
                        status,
                        describe(e));
                return new Result(Outcome.UNKNOWN, status);
            }
        }
        return new Result(Outcome.REJECTED, "카드와 간편결제만 이용할 수 있습니다.");
    }

    /** 토스가 안 된다고 정해 준 답인가. 토스가 아니라 중간의 서버가 답했으면 토스의 오류 코드가 없다. */
    private boolean isRefusal(RestClientException e) {
        if (!(e instanceof RestClientResponseException response)) {
            return false;
        }
        int status = response.getStatusCode().value();
        String code = codeOf(e);
        return response.getStatusCode().is4xxClientError()
                && status != 408
                && status != 429
                && !code.isEmpty()
                && !TEMPORARY.contains(code);
    }

    private static String reasonFor(String code, JsonNode error) {
        if (WRONG_KEY.contains(code)) {
            return "지금은 결제할 수 없습니다.";
        }
        String message = error.path("message").asText("");
        return message.isBlank() ? "결제가 승인되지 않았습니다." : message;
    }

    /** 토스의 오류 코드. 없으면 빈 글자다. */
    private String codeOf(RestClientException e) {
        return e instanceof RestClientResponseException response
                ? bodyOf(response).path("code").asText("")
                : "";
    }

    private JsonNode bodyOf(RestClientResponseException e) {
        try {
            return json.readTree(e.getResponseBodyAsByteArray());
        } catch (IOException notJson) {
            return json.missingNode();
        }
    }

    /** 결제 번호와 키는 남기지 않는다. */
    private String describe(RestClientException e) {
        return e instanceof RestClientResponseException response
                ? response.getStatusCode().value() + " " + codeOf(e)
                : e.getClass().getSimpleName();
    }
}
