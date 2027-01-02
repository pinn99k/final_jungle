package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 회원 탈퇴(R-021, docs/adr.md #435)와, 시간이 지난 임시 계정 지우기(#485). */
@Service
class WithdrawalService {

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
     * @param password 임시 계정(#485)은 보지 않는다
     * @param thisSessionId 이 요청을 보낸 로그인
     * @param logOutThis 이 요청을 보낸 로그인을 푼다
     */
    void withdraw(
            CurrentMember me,
            @Nullable String password,
            String thisSessionId,
            Runnable logOutThis) {
        if (testAccounts.hasEmail(me.email())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "미리 만든 계정은 탈퇴할 수 없습니다.");
        }
        Member member =
                members.findById(me.id())
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        String savedHash = member.getPasswordHash();
        // 임시 계정인지는 요청이 아니라 회원 표로 안다. 비밀번호가 없어 묻지 않는다.
        if (!member.isGuest()) {
            checkPassword(me.id(), member, password);
        }
        erase(me.id(), savedHash, thisSessionId, logOutThis);
    }

    private void checkPassword(long memberId, Member member, @Nullable String password) {
        if (member.isPasswordLocked()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (password == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호를 적어 주세요.");
        }
        String who = String.valueOf(memberId);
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
            isRight = encoder.matches(password, member.getPasswordHash());
        } catch (RuntimeException e) {
            limiter.giveBack(AccountService.RULE, who, attempt);
            throw e;
        }
        if (!isRight) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호가 맞지 않습니다.");
        }
        limiter.forget(AccountService.RULE, who);
    }

    /**
     * 시간이 지난 임시 계정 하나를 탈퇴와 똑같이 지운다. 백엔드 두 대가 함께 해도 한 번만 지우게, 회원 줄을 잠그고 다시 본다.
     *
     * @return 지웠으면 참. 이미 지웠거나, 끝나지 않은 결제나 환불이 있어 다음에 다시 볼 것이면 거짓
     */
    boolean eraseExpired(long memberId) {
        return Boolean.TRUE.equals(
                transaction.execute(status ->
                        store.lockExpired(memberId) && eraseUnlessTrading(memberId, null)));
    }

    /**
     * 지우기와 로그인 풀기를 한 트랜잭션에서 한다. 풀지 못하면 탈퇴도 되돌려, 같은 비밀번호로 다시 할 수 있다. 탈퇴만 남으면 살아 있는 로그인을 풀 방법이 없다.
     *
     * <p>지우는 사이에 새로 들어온 로그인은 남지 않는다. 로그인은 세션을 저장한 뒤 회원 줄을 다시 보는데, 여기서 건 잠금이 풀릴 때까지 기다렸다가 탈퇴한 것을 보고
     * 받지 않는다. 잠그기 전에 본 로그인은 세션이 이미 있어 아래에서 지운다.
     */
    private void erase(
            long memberId, String checkedHash, String thisSessionId, Runnable logOutThis) {
        transaction.executeWithoutResult(status -> {
            // 그사이 탈퇴했거나 다른 기기에서 비밀번호를 바꿨다. 두 경우 모두 이 로그인은 풀린 것이다.
            if (!store.lock(memberId, checkedHash)) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }
            if (!eraseUnlessTrading(memberId, thisSessionId)) {
                throw new BusinessException(
                        ErrorCode.INVALID_STATE, "아직 끝나지 않은 결제나 환불이 있어요. 끝난 뒤에 탈퇴할 수 있어요.");
            }
            logOutThis.run();
        });
    }

    /** 회원 줄을 잠근 트랜잭션에서 부른다. 끝나지 않은 결제나 환불이 있으면 아무것도 지우지 않고 거짓. */
    private boolean eraseUnlessTrading(long memberId, @Nullable String keptSessionId) {
        if (store.hasUnfinishedTrade(memberId)) {
            return false;
        }
        store.erase(memberId, Instant.now());
        logOutAll(memberId, keptSessionId);
        return true;
    }

    // 이 요청의 로그인은 logOutThis가 푼다. 여기서 지우면 요청이 끝날 때 지운 세션을 다시 저장하려 한다.
    private void logOutAll(long memberId, @Nullable String keptSessionId) {
        sessions.findByPrincipalName(String.valueOf(memberId)).keySet().stream()
                .filter(id -> !id.equals(keptSessionId))
                .forEach(sessions::deleteById);
    }
}
