package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.util.Optional;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts/{id}/scenes")
class SceneController {

    private final SceneService service;

    private final TimelineService timelines;

    SceneController(SceneService service, TimelineService timelines) {
        this.timelines = timelines;
        this.service = service;
    }

    @GetMapping("/{productId}")
    ApiResponse<SceneService.Scene> find(
            @PathVariable long id,
            @PathVariable long productId,
            @RequestParam(required = false) Long atMs,
            Optional<CurrentMember> viewer) {
        return ApiResponse.ok(service.find(id, productId, atMs, ReplayManagement.isAdmin(viewer)));
    }

    @GetMapping("/full")
    ApiResponse<TimelineService.ReplayPoint> replayPoint(
            @PathVariable long id, @RequestParam long atMs, Optional<CurrentMember> viewer) {
        return ApiResponse.ok(timelines.replayPoint(id, atMs, ReplayManagement.isAdmin(viewer)));
    }

    @GetMapping("/full/playlist.m3u8")
    ResponseEntity<String> fullPlaylist(
            @PathVariable long id,
            @RequestParam(required = false) Long atMs,
            @RequestParam(required = false) Long positionMs,
            Optional<CurrentMember> viewer) {
        return hls(timelines.fullPlaylist(id, atMs, positionMs, ReplayManagement.isAdmin(viewer)));
    }

    @GetMapping("/{productId}/playlist.m3u8")
    ResponseEntity<String> playlist(
            @PathVariable long id,
            @PathVariable long productId,
            @RequestParam(required = false) Long atMs,
            Optional<CurrentMember> viewer) {
        return hls(service.playlist(id, productId, atMs, ReplayManagement.isAdmin(viewer)));
    }

    /** 재생기가 읽는 것이라 봉투에 담지 않는다. */
    private ResponseEntity<String> hls(String playlist) {
        return ResponseEntity.ok()
                .header("Content-Type", "application/vnd.apple.mpegurl")
                .cacheControl(CacheControl.noStore())
                .body(playlist);
    }
}
