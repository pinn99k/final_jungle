package com.tcomuse.auth;

import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

    private final AccountService service;

    AccountController(AccountService service) {
        this.service = service;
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
}
