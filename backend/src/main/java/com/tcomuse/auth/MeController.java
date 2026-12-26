package com.tcomuse.auth;

import com.tcomuse.global.response.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

    record MeResponse(long id, String email, String nickname, Role role) {

        static MeResponse from(CurrentMember me) {
            return new MeResponse(me.id(), me.email(), me.nickname(), me.role());
        }
    }

    @GetMapping("/api/auth/me")
    ApiResponse<MeResponse> me(CurrentMember me) {
        return ApiResponse.ok(MeResponse.from(me));
    }
}
