package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/showhosts")
class ShowhostController {
    private final ShowhostService service;

    ShowhostController(ShowhostService service) {
        this.service = service;
    }

    @GetMapping("/me")
    ApiResponse<ShowhostProfile> mine(CurrentMember me) {
        return ApiResponse.ok(service.mine(me));
    }

    @PutMapping("/me")
    ApiResponse<ShowhostProfile> save(CurrentMember me, @RequestBody ShowhostProfile profile) {
        return ApiResponse.ok(service.save(me, profile));
    }

    @GetMapping
    ApiResponse<List<ShowhostService.Summary>> search(
            CurrentMember me, @RequestParam(defaultValue = "") String name) {
        return ApiResponse.ok(service.search(me, name));
    }

    @GetMapping("/{id}")
    ApiResponse<ShowhostService.Detail> detail(CurrentMember me, @PathVariable long id) {
        return ApiResponse.ok(service.detail(me, id));
    }
}
