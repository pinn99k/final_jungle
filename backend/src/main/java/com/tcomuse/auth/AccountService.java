package com.tcomuse.auth;

import com.tcomuse.auth.AttemptLimiter.Rule;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 닉네임과 비밀번호를 바꾼다(docs/adr.md #369). */
@Service
class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    // 로그인해 둔 화면 앞에 앉은 다른 사람이 비밀번호를 맞을 때까지 넣어 보지 못하게, 로그인과 같은 횟수로 막는다.
    static final Rule RULE = new Rule("password", 5, Duration.ofMinutes(5), true);

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final TestAccountProperties testAccounts;
    private final AttemptLimiter limiter;
    private final FindByIndexNameSessionRepository<?> sessions;
    private final TransactionTemplate transaction;

    AccountService(
            MemberRepository members,
            PasswordEncoder encoder,
            TestAccountProperties testAccounts,
            AttemptLimiter limiter,
            FindByIndexNameSessionRepository<?> sessions,
            TransactionTemplate transaction) {
        this.members = members;
        this.encoder = encoder;
        this.testAccounts = testAccounts;
        this.limiter = limiter;
        this.sessions = sessions;
        this.transaction = transaction;
    }

    void changeNickname(CurrentMember me, String written) {
        rejectPremade(me);
        String nickname = written.strip();
        if (testAccounts.hasNickname(nickname) || ActiveMembers.looksWithdrawn(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_TAKEN);
        }
        int changed;
        try {
            changed = members.changeNickname(me.id(), nickname);
        } catch (DataIntegrityViolationException e) {
            // 먼저 찾아보고 바꾸면 동시에 바꿀 때 둘 다 없다고 본다. 이 칸에서 어길 수 있는 것은 겹치는 것뿐이다.
            throw new BusinessException(ErrorCode.NICKNAME_TAKEN);
        }
        // 바꾸는 사이에 탈퇴했다.
        if (changed == 0) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }

    void changePassword(
            CurrentMember me, String currentPassword, String newPassword, String keptSessionId) {
        rejectPremade(me);
        PasswordRule.rejectTooLong(newPassword);
        Member member =
                members.findById(me.id())
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        // 비밀번호가 없는 계정이다. 틀린 횟수를 세기 전에 거절한다.
        if (member.isGuest()) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "임시 계정은 비밀번호가 없습니다.");
        }
        String savedHash = member.getPasswordHash();
        String who = String.valueOf(me.id());
        UUID attempt = UUID.randomUUID();
        // 비밀번호를 견주기 전에 센다. 뒤에 세면 한꺼번에 보낸 요청이 모두 지나간다.
        limiter.take(RULE, who, attempt)
                .ifPresent(left -> {
                    throw new BusinessException(
                            ErrorCode.TOO_MANY_ATTEMPTS,
                            "비밀번호를 여러 번 틀렸습니다. %s 다시 시도해 주세요."
                                    .formatted(AttemptLimiter.inMinutes(left)));
                });
        boolean isChanged;
        try {
            isChanged =
                    encoder.matches(currentPassword, savedHash)
                            && replacePassword(
                                    me.id(), savedHash, encoder.encode(newPassword), keptSessionId);
        } catch (RuntimeException e) {
            // 비밀번호를 틀린 것이 아니다.
            limiter.giveBack(RULE, who, attempt);
            throw e;
        }
        if (!isChanged) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "지금 비밀번호가 맞지 않습니다.");
        }
        limiter.forget(RULE, who);
    }

    /**
     * 비밀번호를 바꾸고 나머지 로그인을 푼다. 푸는 데 실패하면 비밀번호도 되돌린다. 바꾼 것만 남으면 끊으려던 로그인이 살아 있는데, 전의 비밀번호로는 다시 바꿀 수도
     * 없다.
     *
     * @return 확인하는 사이에 다른 기기에서 먼저 바꿔 고치지 못했으면 거짓
     */
    private boolean replacePassword(
            long memberId, String checkedHash, String newHash, String keptSessionId) {
        boolean isChanged =
                Boolean.TRUE.equals(
                        transaction.execute(status -> {
                            if (members.changePassword(memberId, checkedHash, newHash) == 0) {
                                return false;
                            }
                            logOutOthers(memberId, keptSessionId);
                            return true;
                        }));
        if (isChanged) {
            // 푸는 동안에는 아직 저장되지 않아 전의 비밀번호로 로그인된다. 그사이 들어온 것도 푼다. 이보다 늦게 끝나는 로그인은
            // SecurityConfig가 비밀번호를 다시 보고 받지 않는다.
            try {
                logOutOthers(memberId, keptSessionId);
            } catch (RuntimeException e) {
                // 비밀번호는 이미 바뀌었고, 바꾸기 전의 로그인은 위에서 풀었다.
                log.warn("비밀번호를 바꾸는 사이에 들어온 로그인이 있는지 보지 못함: 회원 {}", memberId, e);
            }
        }
        return isChanged;
    }

    private void logOutOthers(long memberId, String keptSessionId) {
        sessions.findByPrincipalName(String.valueOf(memberId)).keySet().stream()
                .filter(id -> !id.equals(keptSessionId))
                .forEach(sessions::deleteById);
    }

    /** 여럿이 함께 쓰는 계정이고, 서버를 켤 때마다 정해 둔 이름으로 찾아 비밀번호를 맞춘다. 이름이 바뀌면 찾지 못한다. */
    private void rejectPremade(CurrentMember me) {
        if (testAccounts.hasEmail(me.email())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "미리 만든 계정의 닉네임과 비밀번호는 바꿀 수 없습니다.");
        }
    }
}
