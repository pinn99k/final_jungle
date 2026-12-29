package com.tcomuse.search;

import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
class SearchController {

    private final SearchService service;

    SearchController(SearchService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<SearchResponse> search(
            @RequestParam("q") String sentence, @RequestParam(required = false) String after) {
        return ApiResponse.ok(service.search(sentence, Place.read(after)));
    }

    record Choice(@NotNull Long broadcastId) {}

    @PostMapping("/{id}/choice")
    ApiResponse<Void> choose(@PathVariable UUID id, @Valid @RequestBody Choice choice) {
        service.choose(id, choice.broadcastId());
        return ApiResponse.ok();
    }
}
