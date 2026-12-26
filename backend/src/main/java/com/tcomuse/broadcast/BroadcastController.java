package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts")
class BroadcastController {

    private final BroadcastService service;
    private final BroadcastHostService hostService;
    private final BroadcastVideoService videoService;

    BroadcastController(
            BroadcastService service,
            BroadcastHostService hostService,
            BroadcastVideoService videoService) {
        this.service = service;
        this.hostService = hostService;
        this.videoService = videoService;
    }

    @GetMapping
    ApiResponse<List<LiveBroadcastResponse>> live() {
        return ApiResponse.ok(service.live());
    }

    @GetMapping("/mine")
    ApiResponse<List<MyBroadcastResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(hostService.mine(me));
    }

    @PostMapping("/{id}/ingest")
    ApiResponse<BroadcastVideoService.Ingest> ingest(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(videoService.ingest(id, me.id()).orElse(null));
    }

    @PostMapping("/{id}/start")
    ApiResponse<BroadcastHostService.Started> start(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(hostService.start(id, me.id()));
    }

    @PostMapping("/{id}/end")
    ApiResponse<BroadcastHostService.Ended> end(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(hostService.end(id, me.id()));
    }

    @GetMapping("/{id}")
    ApiResponse<BroadcastResponse> get(@PathVariable long id) {
        return ApiResponse.ok(service.get(id));
    }
}
