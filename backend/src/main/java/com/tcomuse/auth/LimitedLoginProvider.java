package com.tcomuse.auth;

import com.tcomuse.auth.AttemptLimiter.Rule;
import java.time.Duration;
import java.util.UUID;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/** 비밀번호를 여러 번 틀리면 잠시 로그인을 받지 않는다. 막힌 동안에는 맞는 비밀번호도 받지 않는다. */
@Component
class LimitedLoginProvider extends DaoAuthenticationProvider {

    static final Rule RULE = new Rule("login", 5, Duration.ofMinutes(5), true);

    private final AttemptLimiter limiter;

    LimitedLoginProvider(
            MemberLoginService members, PasswordEncoder encoder, AttemptLimiter limiter) {
        super(members);
        setPasswordEncoder(encoder);
        this.limiter = limiter;
    }

    static class TooManyLogins extends AuthenticationException {

        TooManyLogins(Duration left) {
            super("로그인에 여러 번 실패했습니다. %s 다시 시도해 주세요.".formatted(AttemptLimiter.inMinutes(left)));
        }
    }

    @Override
    public Authentication authenticate(Authentication login) {
        String who = who(login);
        UUID attempt = UUID.randomUUID();
        limiter.take(RULE, who, attempt)
                .ifPresent(left -> {
                    throw new TooManyLogins(left);
                });
        Authentication member;
        try {
            member = super.authenticate(login);
        } catch (AuthenticationServiceException e) {
            // DB가 멈춘 것은 비밀번호를 틀린 것이 아니다.
            limiter.giveBack(RULE, who, attempt);
            throw e;
        }
        limiter.forget(RULE, who);
        return member;
    }

    // 이메일만 보면 남의 이메일로 일부러 틀려 그 사람을 막을 수 있고, IP만 보면 같은 와이파이를 쓰는 사람이 함께 막힌다.
    private static String who(Authentication login) {
        String ip = ((WebAuthenticationDetails) login.getDetails()).getRemoteAddress();
        return ip + " " + Member.normalizeEmail(login.getName());
    }
}
