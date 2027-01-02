package com.tcomuse.auth;

import com.tcomuse.auth.AttemptLimiter.Rule;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class SignupService {

    /** 화면에 보이는 이용약관의 버전. 약관을 바꾸면 frontend의 {@code api/auth.ts}와 함께 바꾼다. */
    static final String TERMS_VERSION = "2027-01-01";

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final TestAccountProperties testAccounts;
    private final AttemptLimiter limiter;
    private final OptionalInfoService optionalInfo;
    private final TransactionTemplate transaction;
    private final Rule rule;

    SignupService(
            MemberRepository members,
            PasswordEncoder encoder,
            TestAccountProperties testAccounts,
            AttemptLimiter limiter,
            OptionalInfoService optionalInfo,
            TransactionTemplate transaction,
            @Value("${app.signup.limit-per-ip}") int limitPerIp) {
        this.members = members;
        this.encoder = encoder;
        this.testAccounts = testAccounts;
        this.limiter = limiter;
        this.optionalInfo = optionalInfo;
        this.transaction = transaction;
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
        PasswordRule.rejectTooLong(password);
        requireAgreement(request.termsVersion(), request.over14());
        String email = Member.normalizeEmail(request.email());
        String nickname = request.nickname().strip();
        rejectReserved(email, nickname);
        // 비밀번호를 해시로 바꾸는 데 시간이 걸려, DB 연결을 잡기 전에 한다.
        String passwordHash = encoder.encode(password);
        boolean saved =
                Boolean.TRUE.equals(
                        transaction.execute(status ->
                                insert(email, passwordHash, nickname, request.optionalInfo())));
        if (!saved) {
            throw new BusinessException(
                    members.findByEmail(email).isPresent()
                            ? ErrorCode.EMAIL_TAKEN
                            : ErrorCode.NICKNAME_TAKEN);
        }
    }

    /** 가입과 임시 계정 시작(#485)이 함께 본다. */
    static void requireAgreement(@Nullable String termsVersion, @Nullable Boolean over14) {
        // 화면은 체크하지 않으면 빈 글을 보낸다. 아예 없으면 체크할 칸이 없던, 배포 전에 연 화면이다.
        if (termsVersion == null) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "가입 화면이 바뀌었습니다. 새로 고친 뒤 이용약관을 확인해 주세요.");
        }
        if (termsVersion.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이용약관에 동의해 주세요.");
        }
        if (!TERMS_VERSION.equals(termsVersion)) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "이용약관이 바뀌었습니다. 새로 고친 뒤 다시 확인해 주세요.");
        }
        if (!Boolean.TRUE.equals(over14)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "만 14세 이상만 가입할 수 있습니다.");
        }
    }

    /** 선택 정보를 저장하지 못하면 회원도 만들지 않는다. 회원만 남으면 고쳐서 다시 가입할 때 이미 가입한 이메일이라고 나온다. */
    private boolean insert(
            String email,
            String passwordHash,
            String nickname,
            @Nullable OptionalInfoRequest agreed) {
        if (members.insertIfNew(
                        email,
                        passwordHash,
                        nickname,
                        Role.BUYER.name(),
                        TERMS_VERSION,
                        Instant.now())
                == 0) {
            return false;
        }
        if (agreed != null) {
            optionalInfo.agree(members.findByEmail(email).orElseThrow().getId(), agreed);
        }
        return true;
    }

    /**
     * 미리 만드는 계정은 비밀번호를 정해야 생긴다. 그 전에 누가 그 이메일로 가입하면 다시 켤 때 그 사람의 비밀번호가 잠기거나 바뀌고, 닉네임을 쓰면 계정을 만들다
     * 실패해 서버가 켜지지 않는다.
     */
    private void rejectReserved(String email, String nickname) {
        if (testAccounts.hasEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_TAKEN);
        }
        if (testAccounts.hasNickname(nickname) || ActiveMembers.looksWithdrawn(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_TAKEN);
        }
    }
}
