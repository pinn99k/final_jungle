package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 운영자만 부를 수 있다. {@code SecurityConfig}가 {@code /api/admin/} 아래를 모두 막는다. */
@RestController
@RequestMapping("/api/admin/broadcasts")
class AdminBroadcastController {

    private final AdminBroadcastService service;

    AdminBroadcastController(AdminBroadcastService service) {
        this.service = service;
    }

    // 배포 전에 열어 둔 운영 콘솔은 최근 20건을 배열로 읽는다.
    @GetMapping(value = "/ended", params = "!paged")
    ApiResponse<List<EndedBroadcastResponse>> recentlyEnded() {
        return ApiResponse.ok(service.recentlyEnded());
    }

    @GetMapping(value = "/ended", params = "paged=true")
    ApiResponse<AdminBroadcastService.EndedPage> ended(
            @RequestParam(required = false) @Positive Long before,
            @RequestParam(required = false) @Positive Integer page,
            @RequestParam(defaultValue = "") @Size(max = 200) String q,
            @RequestParam(required = false) EndReason reason,
            @RequestParam(required = false) AdminBroadcastService.Visibility visibility,
            @RequestParam(defaultValue = "false") boolean oldest) {
        return ApiResponse.ok(service.ended(before, q.strip(), reason, visibility, oldest, page));
    }

    // 숫자나 빈 값이 공개 전환으로 해석되지 않도록 정확한 문자열만 받는다.
    record ChangeVisibility(@NotNull @Pattern(regexp = "PUBLIC|PRIVATE") String visibility) {}

    @PutMapping("/{id}/replay-visibility")
    ApiResponse<Void> changeVisibility(
            @PathVariable long id, @Valid @RequestBody ChangeVisibility request) {
        service.changeVisibility(
                id, AdminBroadcastService.Visibility.valueOf(request.visibility()));
        return ApiResponse.ok();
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
