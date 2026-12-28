package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class SignupService {

    // BCrypt는 72바이트까지만 쓴다. 한글은 한 글자가 3바이트라 글자 수로는 잴 수 없다.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final TestAccountProperties testAccounts;

    SignupService(
            MemberRepository members, PasswordEncoder encoder, TestAccountProperties testAccounts) {
        this.members = members;
        this.encoder = encoder;
        this.testAccounts = testAccounts;
    }

    void signup(SignupRequest request) {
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
