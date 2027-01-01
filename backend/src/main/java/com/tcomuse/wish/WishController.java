package com.tcomuse.wish;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wishes")
class WishController {

    private final WishService service;

    WishController(WishService service) {
        this.service = service;
    }

    @GetMapping("/ids")
    ApiResponse<WishIdsResponse> ids(CurrentMember me) {
        return ApiResponse.ok(service.ids(me.id()));
    }

    @GetMapping
    ApiResponse<WishListResponse> list(CurrentMember me) {
        return ApiResponse.ok(service.list(me.id()));
    }

    @PutMapping("/{productId}")
    ApiResponse<Void> add(@PathVariable long productId, CurrentMember me) {
        service.add(me.id(), productId);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{productId}")
    ApiResponse<Void> remove(@PathVariable long productId, CurrentMember me) {
        service.remove(me.id(), productId);
        return ApiResponse.ok();
    }
}
