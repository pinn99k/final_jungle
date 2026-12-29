package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.broadcast.BroadcastReviewService.Reviewed;
import com.tcomuse.broadcast.BroadcastReviewService.Written;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts/{id}/review")
class BroadcastReviewController {

    private final BroadcastReviewService service;

    BroadcastReviewController(BroadcastReviewService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<Reviewed> find(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.find(id, me));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<Reviewed> review(
            @PathVariable long id, @Valid @RequestBody Written written, CurrentMember me) {
        return ApiResponse.ok(service.review(me.id(), id, written));
    }
}
