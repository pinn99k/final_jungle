package com.tcomuse.auth;

import com.tcomuse.auth.AttemptLimiter.Rule;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class SignupService {

    // BCrypt는 72바이트까지만 쓴다. 한글은 한 글자가 3바이트라 글자 수로는 잴 수 없다.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final TestAccountProperties testAccounts;
    private final AttemptLimiter limiter;
    private final Rule rule;

    SignupService(
            MemberRepository members,
            PasswordEncoder encoder,
            TestAccountProperties testAccounts,
            AttemptLimiter limiter,
            @Value("${app.signup.limit-per-ip}") int limitPerIp) {
        this.members = members;
        this.encoder = encoder;
        this.testAccounts = testAccounts;
        this.limiter = limiter;
        this.rule = new Rule("signup", limitPerIp, Duration.ofMinutes(10), false);
    }

    /** 한 IP에서 정해진 횟수까지만 가입할 수 있다. 실패한 것은 세지 않아, 이미 쓰는 닉네임을 고쳐 다시 가입하는 사람은 막히지 않는다. */
    void signup(SignupRequest request, String ip) {
        UUID attempt = UUID.randomUUID();
        limiter.take(rule, ip, attempt)
                .ifPresent(left -> {
                    throw new BusinessException(
                            ErrorCode.TOO_MANY_ATTEMPTS,
                            "지금 가입이 몰렸습니다. %s 다시 시도해 주세요."
                                    .formatted(AttemptLimiter.inMinutes(left)));
                });
        try {
            save(request);
        } catch (RuntimeException e) {
            limiter.giveBack(rule, ip, attempt);
            throw e;
        }
    }

    private void save(SignupRequest request) {
        String password = request.password();
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호가 너무 깁니다. 더 짧게 적어 주세요.");
        }
        String email = Member.normalizeEmail(request.email());
        String nickname = request.nickname().strip();
        rejectReserved(email, nickname);
        int saved =
                members.insertIfNew(
                        email,
                        encoder.encode(password),
                        nickname,
                        Role.BUYER.name(),
                        Instant.now());
        if (saved == 0) {
            throw new BusinessException(
                    members.findByEmail(email).isPresent()
                            ? ErrorCode.EMAIL_TAKEN
                            : ErrorCode.NICKNAME_TAKEN);
        }
    }

    /**
     * 미리 만드는 계정은 비밀번호를 정해야 생긴다. 그 전에 누가 그 이메일로 가입하면 다시 켤 때 그 사람의 비밀번호가 잠기거나 바뀌고, 닉네임을 쓰면 계정을 만들다
     * 실패해 서버가 켜지지 않는다.
     */
    private void rejectReserved(String email, String nickname) {
        for (var account : testAccounts.members()) {
            if (Member.normalizeEmail(account.email()).equals(email)) {
                throw new BusinessException(ErrorCode.EMAIL_TAKEN);
            }
            if (account.nickname().equalsIgnoreCase(nickname)) {
                throw new BusinessException(ErrorCode.NICKNAME_TAKEN);
            }
        }
    }
}
