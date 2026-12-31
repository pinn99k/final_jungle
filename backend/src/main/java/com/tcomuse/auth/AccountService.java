package com.tcomuse.auth;

import com.tcomuse.auth.AttemptLimiter.Rule;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Service;

/** 닉네임과 비밀번호를 바꾼다(docs/adr.md #369). */
@Service
class AccountService {

    // 로그인해 둔 화면 앞에 앉은 다른 사람이 비밀번호를 맞을 때까지 넣어 보지 못하게, 로그인과 같은 횟수로 막는다.
    static final Rule RULE = new Rule("password", 5, Duration.ofMinutes(5), true);

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final TestAccountProperties testAccounts;
    private final AttemptLimiter limiter;
    private final FindByIndexNameSessionRepository<?> sessions;

    AccountService(
            MemberRepository members,
            PasswordEncoder encoder,
            TestAccountProperties testAccounts,
            AttemptLimiter limiter,
            FindByIndexNameSessionRepository<?> sessions) {
        this.members = members;
        this.encoder = encoder;
        this.testAccounts = testAccounts;
        this.limiter = limiter;
        this.sessions = sessions;
    }

    void changeNickname(CurrentMember me, String written) {
        rejectPremade(me);
        String nickname = written.strip();
        if (testAccounts.hasNickname(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_TAKEN);
        }
        try {
            members.changeNickname(me.id(), nickname);
        } catch (DataIntegrityViolationException e) {
            // 먼저 찾아보고 바꾸면 동시에 바꿀 때 둘 다 없다고 본다. 이 칸에서 어길 수 있는 것은 겹치는 것뿐이다.
            throw new BusinessException(ErrorCode.NICKNAME_TAKEN);
        }
    }

    void changePassword(
            CurrentMember me, String currentPassword, String newPassword, String keptSessionId) {
        rejectPremade(me);
        PasswordRule.rejectTooLong(newPassword);
        String savedHash =
                members.findById(me.id())
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED))
                        .getPasswordHash();
        String who = String.valueOf(me.id());
        // 비밀번호를 견주기 전에 센다. 뒤에 세면 한꺼번에 보낸 요청이 모두 지나간다.
        limiter.take(RULE, who, UUID.randomUUID())
                .ifPresent(left -> {
                    throw new BusinessException(
                            ErrorCode.TOO_MANY_ATTEMPTS,
                            "비밀번호를 여러 번 틀렸습니다. %s 다시 시도해 주세요."
                                    .formatted(AttemptLimiter.inMinutes(left)));
                });
        // 확인하는 사이에 다른 기기에서 먼저 바꿨으면 지금 비밀번호가 아니다.
        if (!encoder.matches(currentPassword, savedHash)
                || members.changePassword(me.id(), savedHash, encoder.encode(newPassword)) == 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "지금 비밀번호가 맞지 않습니다.");
        }
        limiter.forget(RULE, who);
        sessions.findByPrincipalName(who).keySet().stream()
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
