package com.tcomuse.broadcast;

import com.tcomuse.auth.LoginMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts")
class BroadcastController {

    private final BroadcastService broadcastService;

    BroadcastController(BroadcastService broadcastService) {
        this.broadcastService = broadcastService;
    }

    record CreateRequest(
            @NotBlank(message = "제목은 필수입니다.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
                    String title) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<BroadcastResponse> create(
            @Valid @RequestBody CreateRequest request, @AuthenticationPrincipal LoginMember host) {
        return ApiResponse.ok(broadcastService.create(request.title(), host.getId()));
    }

    @GetMapping
    ApiResponse<List<BroadcastResponse>> list(
            @RequestParam(required = false) BroadcastStatus status) {
        return ApiResponse.ok(broadcastService.list(status));
    }

    @GetMapping("/{id}")
    ApiResponse<BroadcastResponse> get(@PathVariable long id) {
        return ApiResponse.ok(broadcastService.get(id));
    }

    @PostMapping("/{id}/start")
    ApiResponse<BroadcastResponse> start(
            @PathVariable long id, @AuthenticationPrincipal LoginMember host) {
        return ApiResponse.ok(broadcastService.start(id, host.getId()));
    }

    @PostMapping("/{id}/end")
    ApiResponse<BroadcastResponse> end(
            @PathVariable long id, @AuthenticationPrincipal LoginMember host) {
        return ApiResponse.ok(broadcastService.end(id, host.getId()));
    }
}
