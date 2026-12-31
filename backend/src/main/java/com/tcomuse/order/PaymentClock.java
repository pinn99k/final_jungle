package com.tcomuse.order;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 손님이 돌아오지 않아도 결제를 끝낸다. 시간이 지난 주문의 재고를 풀고, 답을 못 들은 승인과 환불을 다시 묻는다. */
@Component
class PaymentClock {

    private static final Logger log = LoggerFactory.getLogger(PaymentClock.class);

    private final PaymentService payments;
    private final TossClient toss;

    PaymentClock(PaymentService payments, TossClient toss) {
        this.payments = payments;
        this.toss = toss;
    }

    @Scheduled(fixedDelay = 5_000, scheduler = "paymentScheduler")
    void releaseOverdue() {
        run("시간이 지난 주문의 재고를 풀지 못함", () -> payments.releaseOverdue(Instant.now()));
    }

    @Scheduled(fixedDelay = 10_000, scheduler = "paymentScheduler")
    void askUnanswered() {
        // 키를 뺀 동안에는 토스가 답해 주지 않는다. 키가 돌아올 때까지 그대로 둔다.
        if (toss.isReady()) {
            run("답을 못 들은 결제를 묻지 못함", () -> payments.askUnanswered(Instant.now()));
        }
    }

    /** 위와 나눠 둔다. 토스가 승인에 늦게 답하는 동안에도 환불은 나간다. */
    @Scheduled(fixedDelay = 10_000, scheduler = "paymentScheduler")
    void refundUnanswered() {
        if (toss.isReady()) {
            run("환불을 다시 부탁하지 못함", () -> payments.refundUnanswered(Instant.now()));
        }
    }

    /** DB가 잠깐 답하지 않아도 다음 차례에 다시 한다. */
    private static void run(String failure, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            log.error(failure, e);
        }
    }
}
