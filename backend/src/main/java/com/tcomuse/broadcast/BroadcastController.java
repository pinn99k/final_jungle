package com.tcomuse.broadcast;

import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts")
class BroadcastController {

    private final BroadcastService service;

    BroadcastController(BroadcastService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<List<LiveBroadcastResponse>> live() {
        return ApiResponse.ok(service.live());
    }

    @GetMapping("/{id}")
    ApiResponse<BroadcastResponse> get(@PathVariable long id) {
        return ApiResponse.ok(service.get(id));
    }
}
