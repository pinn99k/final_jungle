package com.tcomuse.notification;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
class NotificationController {

    private final NotificationService service;

    NotificationController(NotificationService service) {
        this.service = service;
    }

    /** {@code before}를 보내지 않으면 가장 최근 것부터다. */
    @GetMapping
    ApiResponse<NotificationPageResponse> list(
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before, CurrentMember me) {
        return ApiResponse.ok(service.find(me.id(), before));
    }

    @GetMapping("/unread-count")
    ApiResponse<UnreadCountResponse> unreadCount(CurrentMember me) {
        return ApiResponse.ok(service.countUnread(me.id()));
    }

    @PostMapping("/read")
    ApiResponse<UnreadCountResponse> read(
            @Valid @RequestBody ReadRequest request, CurrentMember me) {
        return ApiResponse.ok(service.readUpTo(me.id(), request.upTo()));
    }
}
