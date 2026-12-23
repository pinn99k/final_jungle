package com.tcomuse.global.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 로그인(#95) 전까지 쓰는 로컬 전용 임시 사용자. {@code X-Dev-Member-Id} 헤더의 숫자를 회원 ID로 믿는다.
 *
 * <p>누구나 헤더를 꾸밀 수 있으므로 운영에서는 이 구현을 쓰지 않는다.
 */
@Component
@Profile("local")
class LocalCurrentMember implements CurrentMember {

    static final String HEADER = "X-Dev-Member-Id";

    private final HttpServletRequest request;

    LocalCurrentMember(HttpServletRequest request) {
        this.request = request;
    }

    @Override
    public long requireId() {
        String value = request.getHeader(HEADER);
        if (value == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, HEADER + " 헤더는 숫자여야 합니다.");
        }
    }
}
