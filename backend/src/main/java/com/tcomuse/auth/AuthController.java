package com.tcomuse.auth;

import com.tcomuse.global.response.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인과 로그아웃은 {@link SecurityConfig}의 필터가 처리한다. */
@RestController
class AuthController {

    @GetMapping("/api/auth/me")
    ApiResponse<MemberResponse> me(@AuthenticationPrincipal LoginMember member) {
        return ApiResponse.ok(MemberResponse.from(member));
    }
}
