package com.tcomuse.broadcast;

import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ShowcaseController {
    private final ShowcaseService showcase;

    ShowcaseController(ShowcaseService showcase) {
        this.showcase = showcase;
    }

    @GetMapping("/api/broadcasts/replays")
    ApiResponse<List<ShowcaseService.Show>> replays(
            @RequestParam(required = false) Long productId) {
        return ApiResponse.ok(showcase.replays(productId));
    }

    @GetMapping("/api/profiles/{id}")
    ApiResponse<ShowcaseService.Profile> profile(
            @PathVariable long id, @RequestParam(required = false) Long before) {
        return ApiResponse.ok(showcase.profile(id, before));
    }
}
