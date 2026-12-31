package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

    record MeResponse(long id, String email, String nickname, Role role) {

        static MeResponse of(CurrentMember me, String nickname) {
            return new MeResponse(me.id(), me.email(), nickname, me.role());
        }
    }

    private final MemberRepository members;

    MeController(MemberRepository members) {
        this.members = members;
    }

    @GetMapping("/api/auth/me")
    ApiResponse<MeResponse> me(CurrentMember me) {
        String nickname =
                members.findNickname(me.id())
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        return ApiResponse.ok(MeResponse.of(me, nickname));
    }
}
