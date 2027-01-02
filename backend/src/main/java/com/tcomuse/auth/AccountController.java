package com.tcomuse.auth;

import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 회원이 자기 계정을 고친다. */
@RestController
@RequestMapping("/api/auth/me")
class AccountController {

    record NicknameRequest(@Nickname String nickname) {}

    record PasswordRequest(
            @NotNull(message = "지금 비밀번호를 적어 주세요.") String currentPassword,
            @NotNull(message = "새 비밀번호를 적어 주세요.")
                    @Size(min = PasswordRule.MIN_LENGTH, message = PasswordRule.TOO_SHORT)
                    String newPassword) {}

    /** 임시 계정(#485)은 비밀번호가 없다. 보통 회원이 빠뜨리면 서비스가 거절한다. */
    record WithdrawalRequest(@Nullable String password) {}

    private final AccountService service;
    private final WithdrawalService withdrawals;

    AccountController(AccountService service, WithdrawalService withdrawals) {
        this.service = service;
        this.withdrawals = withdrawals;
    }

    @PutMapping("/nickname")
    ApiResponse<Void> changeNickname(
            @Valid @RequestBody NicknameRequest request, CurrentMember me) {
        service.changeNickname(me, request.nickname());
        return ApiResponse.ok();
    }

    /** 이 요청을 보낸 로그인만 남기고 나머지는 모두 푼다. */
    @PutMapping("/password")
    ApiResponse<Void> changePassword(
            @Valid @RequestBody PasswordRequest request, CurrentMember me, HttpSession session) {
        service.changePassword(
                me, request.currentPassword(), request.newPassword(), session.getId());
        return ApiResponse.ok();
    }

    /** 이 회원의 로그인을 모두 푼다. 이 요청을 보낸 로그인도 풀린다. */
    @PostMapping("/withdrawal")
    ApiResponse<Void> withdraw(
            @Valid @RequestBody WithdrawalRequest request,
            CurrentMember me,
            HttpServletRequest http) {
        withdrawals.withdraw(me, request.password(), http.getSession().getId(), () -> logOut(http));
        return ApiResponse.ok();
    }

    // 세션만 지우지 않고 로그아웃을 거치면 CSRF 토큰 쿠키도 지워져, 다른 탭이 로그인이 바뀐 것을 안다.
    private static void logOut(HttpServletRequest http) {
        try {
            http.logout();
        } catch (ServletException e) {
            throw new IllegalStateException("로그인을 풀지 못했습니다.", e);
        }
    }
}
