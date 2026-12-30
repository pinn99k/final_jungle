package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai-broadcasts")
class AiBroadcastController {

    private final AiBroadcastService service;
    private final boolean autoStart;
    private final Duration leadTime;

    AiBroadcastController(
            AiBroadcastService service,
            @Value("${app.ai-broadcast.auto-start}") boolean autoStart,
            @Value("${app.ai-broadcast.lead-time}") Duration leadTime) {
        this.service = service;
        this.autoStart = autoStart;
        this.leadTime = leadTime;
    }

    /** {@code leadMinutes}는 맡기거나 시각을 바꾸는 때부터 시작까지 두어야 하는 시간이다. */
    record Availability(boolean open, long leadMinutes) {}

    /** 승인해도 켜지지 않는 서버에서는 화면이 맡기기를 권하지 않는다. */
    @GetMapping("/availability")
    ApiResponse<Availability> availability() {
        return ApiResponse.ok(new Availability(autoStart, leadTime.toMinutes()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<AiBroadcastResponse> entrust(
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody AiBroadcastRequest request,
            CurrentMember me) {
        return ApiResponse.ok(service.entrust(me.id(), requestId, request));
    }

    @GetMapping("/{id}")
    ApiResponse<AiBroadcastResponse> get(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.get(me.id(), id));
    }

    record Answers(@NotNull List<AiBroadcastService.@NotNull Answer> answers) {}

    @PostMapping("/{id}/answers")
    ApiResponse<AiBroadcastResponse> answer(
            @PathVariable long id, @Valid @RequestBody Answers request, CurrentMember me) {
        return ApiResponse.ok(service.answer(me.id(), id, request.answers()));
    }

    @PostMapping("/{id}/stories/{storyId}")
    ApiResponse<AiBroadcastResponse> change(
            @PathVariable long id,
            @PathVariable String storyId,
            @RequestBody AiBroadcastService.StoryChange request,
            CurrentMember me) {
        return ApiResponse.ok(service.change(me.id(), id, storyId, request));
    }

    @PostMapping("/{id}/retry")
    ApiResponse<AiBroadcastResponse> retry(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.retry(me.id(), id));
    }

    record Approval(@NotNull(message = "시작 시각을 골라 주세요.") Instant startsAt) {}

    @PostMapping("/{id}/approval")
    ApiResponse<AiBroadcastResponse> approve(
            @PathVariable long id, @Valid @RequestBody Approval request, CurrentMember me) {
        return ApiResponse.ok(service.approve(me.id(), id, request.startsAt()));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> cancel(@PathVariable long id, CurrentMember me) {
        service.cancel(me.id(), id);
        return ApiResponse.ok();
    }
}
