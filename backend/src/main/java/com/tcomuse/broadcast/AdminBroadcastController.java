package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 운영자만 부를 수 있다. {@code SecurityConfig}가 {@code /api/admin/} 아래를 모두 막는다. */
@RestController
@RequestMapping("/api/admin/broadcasts")
class AdminBroadcastController {

    private final AdminBroadcastService service;

    AdminBroadcastController(AdminBroadcastService service) {
        this.service = service;
    }

    @GetMapping("/ended")
    ApiResponse<List<EndedBroadcastResponse>> ended() {
        return ApiResponse.ok(service.recentlyEnded());
    }

    @GetMapping("/speech-warnings")
    ApiResponse<List<SpeechWarningRecord>> speechWarnings() {
        return ApiResponse.ok(service.speechWarnings());
    }

    @PostMapping("/{id}/end")
    ApiResponse<AdminBroadcastService.Ended> end(
            @PathVariable long id,
            @Valid @RequestBody EndByOperatorRequest request,
            CurrentMember me) {
        return ApiResponse.ok(service.end(id, me.id(), request.note()));
    }
}
