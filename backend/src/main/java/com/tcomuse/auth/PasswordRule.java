package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;

/** 새로 정하는 비밀번호의 길이. 가입할 때와 바꿀 때 똑같이 본다. */
final class PasswordRule {

    static final int MIN_LENGTH = 8;
    static final String TOO_SHORT = "비밀번호는 8자 이상 적어 주세요.";

    // BCrypt는 72바이트까지만 쓴다. 한글은 한 글자가 3바이트라 글자 수로는 잴 수 없다.
    private static final int MAX_BYTES = 72;

    private PasswordRule() {}

    static void rejectTooLong(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호가 너무 깁니다. 더 짧게 적어 주세요.");
        }
    }
}
