package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import java.time.Instant;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

    /**
     * @param email 임시 계정(#485)은 비어 있다
     * @param expiresAt 임시 계정이 사라지는 때. 보통 회원은 비어 있다
     */
    record MeResponse(
            long id,
            @Nullable String email,
            String nickname,
            Role role,
            @Nullable Instant expiresAt) {

        static MeResponse of(CurrentMember me, String nickname, @Nullable Instant expiresAt) {
            return new MeResponse(me.id(), me.email(), nickname, me.role(), expiresAt);
        }
    }

    private final MemberRepository members;

    MeController(MemberRepository members) {
        this.members = members;
    }

    @GetMapping("/api/auth/me")
    ApiResponse<MeResponse> me(CurrentMember me) {
        var profile =
                members.findProfile(me.id())
                        .filter(found -> found.getNickname() != null)
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        return ApiResponse.ok(MeResponse.of(me, profile.getNickname(), profile.getExpiresAt()));
    }
}
