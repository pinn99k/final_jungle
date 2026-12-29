package com.tcomuse.recruitment;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recruitments")
class RecruitmentController {

    private final RecruitmentService service;

    RecruitmentController(RecruitmentService service) {
        this.service = service;
    }

    /** {@code before}를 보내지 않으면 가장 최근 것부터다. */
    @GetMapping
    ApiResponse<RecruitmentPageResponse> open(
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before) {
        return ApiResponse.ok(service.findOpen(before));
    }

    @GetMapping("/mine")
    ApiResponse<List<RecruitmentResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(service.findMine(me.id()));
    }

    @GetMapping("/{id}")
    ApiResponse<RecruitmentResponse> detail(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.find(me, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<RecruitmentResponse> post(
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody RecruitmentRequest request,
            CurrentMember me) {
        return ApiResponse.ok(service.post(me.id(), requestId, request));
    }

    @PostMapping("/{id}/close")
    ApiResponse<RecruitmentResponse> close(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.close(me.id(), id));
    }
}
