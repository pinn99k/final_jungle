package com.tcomuse.global.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 로컬이 아닌 환경에서는 로그인(#95)이 붙을 때까지 로그인이 필요한 요청을 모두 거부한다. */
@Component
@Profile("!local")
class NoLoginCurrentMember implements CurrentMember {

    @Override
    public long requireId() {
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
}
