package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 가입 없이 써 보는 임시 계정을 만들고 그 자리에서 로그인시킨다(R-008, #485). */
@RestController
class GuestController {

    /** 약관과 나이는 가입할 때와 같이 본다. */
    record GuestRequest(@Nullable String termsVersion, @Nullable Boolean over14) {}

    // 방송만 보는 동안에는 요청이 없다. 계정이 살아 있는 동안에는 풀리지 않게 계정의 수명만큼 둔다. 보통 회원은 12시간 그대로다.
    private static final Duration SESSION_IDLE = GuestService.LIFETIME;

    private final GuestService service;
    private final ActiveMembers activeMembers;

    GuestController(GuestService service, ActiveMembers activeMembers) {
        this.service = service;
        this.activeMembers = activeMembers;
    }

    @PostMapping("/api/auth/guest")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<MeController.MeResponse> start(
            @RequestBody GuestRequest request,
            Optional<CurrentMember> me,
            HttpServletRequest http,
            HttpServletResponse response) {
        // 다른 탭에서 먼저 로그인했다. 새로 만들면 그 로그인이 바뀐다.
        if (me.isPresent()) {
            // 시간이 지났는데 아직 지우지 못한 임시 계정이다. 화면이 새로 고치지 않고 까닭을 보이게 가른다.
            if (activeMembers.isExpired(me.get().id())) {
                throw new BusinessException(ErrorCode.GUEST_EXPIRED);
            }
            throw new BusinessException(ErrorCode.INVALID_STATE, "이미 로그인해 있습니다.");
        }
        GuestService.Guest guest = service.create(request, http.getRemoteAddr());
        SecurityConfig.logIn(guest.login(), http, response);
        http.getSession().setMaxInactiveInterval((int) SESSION_IDLE.toSeconds());
        return ApiResponse.ok(
                MeController.MeResponse.of(
                        guest.login().toCurrentMember(),
                        guest.login().getNickname(),
                        guest.expiresAt()));
    }
}
