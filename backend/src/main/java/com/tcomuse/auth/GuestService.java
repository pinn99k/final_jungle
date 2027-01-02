package com.tcomuse.auth;

import com.tcomuse.auth.AttemptLimiter.Rule;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** 임시 계정을 만든다(R-008, docs/adr.md #485). */
@Service
class GuestService {

    static final Duration LIFETIME = Duration.ofHours(24);

    private static final List<String> MOODS =
            List.of("포근한", "반짝이는", "산뜻한", "느긋한", "상냥한", "명랑한", "싱그러운", "다정한", "씩씩한", "차분한");
    private static final List<String> FRUITS =
            List.of("살구", "자두", "복숭아", "앵두", "모과", "유자", "감귤", "대추", "머루", "다래");
    // 닉네임이 겹치면 다시 짓는다. 가짓수가 90만이라 여기까지 가는 일은 없다.
    private static final int NAMINGS = 10;

    private final JdbcClient jdbc;
    private final TestAccountProperties testAccounts;
    private final AttemptLimiter limiter;
    private final Rule rule;

    GuestService(
            JdbcClient jdbc,
            TestAccountProperties testAccounts,
            AttemptLimiter limiter,
            @Value("${app.guest.limit-per-ip}") int limitPerIp) {
        this.jdbc = jdbc;
        this.testAccounts = testAccounts;
        this.limiter = limiter;
        this.rule = new Rule("guest", limitPerIp, Duration.ofMinutes(10), false);
    }

    record Guest(LoginMember login, Instant expiresAt) {}

    /** 한 IP에서 정해진 수까지만 만든다. 가입(#273)과 따로 세고, 가입처럼 실패한 것은 세지 않는다. */
    Guest create(GuestController.GuestRequest request, String ip) {
        UUID attempt = UUID.randomUUID();
        limiter.take(rule, ip, attempt)
                .ifPresent(left -> {
                    throw new BusinessException(
                            ErrorCode.TOO_MANY_ATTEMPTS,
                            "지금 시작하는 사람이 몰렸습니다. %s 다시 시도해 주세요."
                                    .formatted(AttemptLimiter.inMinutes(left)));
                });
        try {
            return save(request);
        } catch (RuntimeException e) {
            limiter.giveBack(rule, ip, attempt);
            throw e;
        }
    }

    private Guest save(GuestController.GuestRequest request) {
        SignupService.requireAgreement(request.termsVersion(), request.over14());
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant expiresAt = now.plus(LIFETIME);
        for (int i = 0; i < NAMINGS; i++) {
            String nickname = newNickname();
            if (testAccounts.hasNickname(nickname) || ActiveMembers.looksWithdrawn(nickname)) {
                continue;
            }
            Optional<Long> id = insert(nickname, now, expiresAt);
            if (id.isPresent()) {
                // 비밀번호는 무엇과도 맞지 않는 값이고 이메일도 없어, 로그인 화면으로는 들어올 수 없다.
                return new Guest(
                        new LoginMember(
                                id.get(), null, Member.LOCKED_PASSWORD, nickname, Role.BUYER),
                        expiresAt);
            }
        }
        throw new IllegalStateException("겹치지 않는 임시 계정 닉네임을 짓지 못했습니다.");
    }

    private static String newNickname() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "%s %s %d"
                .formatted(
                        MOODS.get(random.nextInt(MOODS.size())),
                        FRUITS.get(random.nextInt(FRUITS.size())),
                        random.nextInt(1_000, 10_000));
    }

    /** 닉네임이 겹치면 넣지 않고 비어 있다. 약관은 만든 때에 동의한 것이다. */
    private Optional<Long> insert(String nickname, Instant now, Instant expiresAt) {
        return jdbc.sql(
                        """
                        INSERT INTO members
                            (password_hash, nickname, role, created_at,
                             terms_version, terms_agreed_at, expires_at)
                        VALUES (:locked, :nickname, :role, :now, :version, :now, :expiresAt)
                        ON CONFLICT DO NOTHING
                        RETURNING id
                        """)
                .param("locked", Member.LOCKED_PASSWORD)
                .param("nickname", nickname)
                .param("role", Role.BUYER.name())
                .param("now", Timestamp.from(now))
                .param("version", SignupService.TERMS_VERSION)
                .param("expiresAt", Timestamp.from(expiresAt))
                .query(Long.class)
                .optional();
    }
}
