package com.tcomuse.like;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.util.Optional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts/{id}/like")
class LikeController {

    private final LikeService service;

    LikeController(LikeService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<LikeResponse> get(@PathVariable long id, Optional<CurrentMember> me) {
        return ApiResponse.ok(service.get(id, me.map(CurrentMember::id)));
    }

    @PutMapping
    ApiResponse<Void> like(@PathVariable long id, CurrentMember me) {
        service.like(id, me.id());
        return ApiResponse.ok();
    }

    @DeleteMapping
    ApiResponse<Void> cancel(@PathVariable long id, CurrentMember me) {
        service.cancel(id, me.id());
        return ApiResponse.ok();
    }
}
