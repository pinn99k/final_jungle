package com.tcomuse.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 시간이 지난 임시 계정을 지운다(#485). 끝나지 않은 결제나 환불이 있으면 남겨 두고 다음에 다시 본다. */
@Component
@EnableScheduling
class GuestEraser {

    private static final Logger log = LoggerFactory.getLogger(GuestEraser.class);

    private final WithdrawalStore store;
    private final WithdrawalService withdrawals;

    GuestEraser(WithdrawalStore store, WithdrawalService withdrawals) {
        this.store = store;
        this.withdrawals = withdrawals;
    }

    // 시험은 시간을 길게 잡고 eraseExpired를 직접 부른다.
    @Scheduled(
            fixedDelayString = "${app.guest.erase-every:PT1M}",
            initialDelayString = "${app.guest.erase-every:PT1M}")
    void eraseExpired() {
        for (long memberId : store.findExpired()) {
            // 회원마다 트랜잭션이 따로다. 한 사람이 실패해도 나머지는 지우고, 실패한 사람은 다음 차례에 다시 한다.
            try {
                withdrawals.eraseExpired(memberId);
            } catch (RuntimeException e) {
                log.error("시간이 지난 임시 계정을 지우지 못함: 회원 {}", memberId, e);
            }
        }
    }
}
