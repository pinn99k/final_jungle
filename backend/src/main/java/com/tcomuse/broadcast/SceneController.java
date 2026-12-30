package com.tcomuse.broadcast;

import com.tcomuse.global.response.ApiResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts/{id}/scenes/{productId}")
class SceneController {

    private final SceneService service;

    SceneController(SceneService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<SceneService.Scene> find(
            @PathVariable long id,
            @PathVariable long productId,
            @RequestParam(required = false) Long atMs) {
        return ApiResponse.ok(service.find(id, productId, atMs));
    }

    /** 재생기가 읽는 것이라 봉투에 담지 않는다. */
    @GetMapping("/playlist.m3u8")
    ResponseEntity<String> playlist(
            @PathVariable long id,
            @PathVariable long productId,
            @RequestParam(required = false) Long atMs) {
        return ResponseEntity.ok()
                .header("Content-Type", "application/vnd.apple.mpegurl")
                .cacheControl(CacheControl.noStore())
                .body(service.playlist(id, productId, atMs));
    }
}
