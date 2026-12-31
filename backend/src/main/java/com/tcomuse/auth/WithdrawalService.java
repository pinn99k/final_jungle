package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 회원 탈퇴(R-021, docs/adr.md #435). */
@Service
class WithdrawalService {

    private static final Logger log = LoggerFactory.getLogger(WithdrawalService.class);

    private final MemberRepository members;
    private final WithdrawalStore store;
    private final PasswordEncoder encoder;
    private final TestAccountProperties testAccounts;
    private final AttemptLimiter limiter;
    private final FindByIndexNameSessionRepository<?> sessions;
    private final TransactionTemplate transaction;

    WithdrawalService(
            MemberRepository members,
            WithdrawalStore store,
            PasswordEncoder encoder,
            TestAccountProperties testAccounts,
            AttemptLimiter limiter,
            FindByIndexNameSessionRepository<?> sessions,
            TransactionTemplate transaction) {
        this.members = members;
        this.store = store;
        this.encoder = encoder;
        this.testAccounts = testAccounts;
        this.limiter = limiter;
        this.sessions = sessions;
        this.transaction = transaction;
    }

    /**
     * @param thisSessionId 이 요청을 보낸 로그인
     * @param logOutThis 이 요청을 보낸 로그인을 푼다
     */
    void withdraw(CurrentMember me, String password, String thisSessionId, Runnable logOutThis) {
        if (testAccounts.hasEmail(me.email())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "미리 만든 계정은 탈퇴할 수 없습니다.");
        }
        Member member =
                members.findById(me.id())
                        .filter(found -> !found.isPasswordLocked())
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        String savedHash = member.getPasswordHash();
        String who = String.valueOf(me.id());
        UUID attempt = UUID.randomUUID();
        // 비밀번호 바꾸기와 함께 센다. 따로 세면 로그인해 둔 화면 앞의 사람이 두 배로 넣어 볼 수 있다.
        limiter.take(AccountService.RULE, who, attempt)
                .ifPresent(left -> {
                    throw new BusinessException(
                            ErrorCode.TOO_MANY_ATTEMPTS,
                            "비밀번호를 여러 번 틀렸습니다. %s 다시 시도해 주세요."
                                    .formatted(AttemptLimiter.inMinutes(left)));
                });
        boolean isRight;
        try {
            isRight = encoder.matches(password, savedHash);
        } catch (RuntimeException e) {
            limiter.giveBack(AccountService.RULE, who, attempt);
            throw e;
        }
        if (!isRight) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호가 맞지 않습니다.");
        }
        limiter.forget(AccountService.RULE, who);
        erase(me.id(), savedHash, thisSessionId, logOutThis);
    }

    /**
     * 지우기와 로그인 풀기를 한 트랜잭션에서 한다. 풀지 못하면 탈퇴도 되돌려, 같은 비밀번호로 다시 할 수 있다. 탈퇴만 남으면 살아 있는 로그인을 풀 방법이 없다.
     */
    private void erase(
            long memberId, String checkedHash, String thisSessionId, Runnable logOutThis) {
        transaction.executeWithoutResult(status -> {
            // 그사이 탈퇴했거나 다른 기기에서 비밀번호를 바꿨다. 두 경우 모두 이 로그인은 풀린 것이다.
            if (!store.lock(memberId, checkedHash)) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }
            if (store.hasUnfinishedTrade(memberId)) {
                throw new BusinessException(
                        ErrorCode.INVALID_STATE, "아직 끝나지 않은 결제나 환불이 있어요. 끝난 뒤에 탈퇴할 수 있어요.");
            }
            store.erase(memberId, Instant.now());
            logOutAll(memberId, thisSessionId);
            logOutThis.run();
        });
        // 푸는 동안에는 아직 저장되지 않아 로그인된다. 그사이 들어온 것도 푼다. 이보다 늦게 끝나는 로그인은 SecurityConfig가 비밀번호를 다시 보고 받지
        // 않는다.
        try {
            logOutAll(memberId, thisSessionId);
        } catch (RuntimeException e) {
            // 탈퇴는 이미 끝났고, 그 전의 로그인은 위에서 풀었다.
            log.warn("탈퇴하는 사이에 들어온 로그인이 있는지 보지 못함: 회원 {}", memberId, e);
        }
    }

    // 이 요청의 로그인은 logOutThis가 푼다. 여기서 지우면 요청이 끝날 때 지운 세션을 다시 저장하려 한다.
    private void logOutAll(long memberId, String thisSessionId) {
        sessions.findByPrincipalName(String.valueOf(memberId)).keySet().stream()
                .filter(id -> !id.equals(thisSessionId))
                .forEach(sessions::deleteById);
    }
}
