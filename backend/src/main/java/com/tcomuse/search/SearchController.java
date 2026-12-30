package com.tcomuse.search;

import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.product.ProductSort;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.util.MultiValueMap;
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
            @RequestParam("q") String sentence,
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(required = false) ProductSort sort,
            @RequestParam(required = false) Integer minPrice,
            @RequestParam(required = false) Integer maxPrice,
            @RequestParam(required = false) String after) {
        return ApiResponse.ok(
                service.search(
                        said(sentence, params),
                        new Chosen(sort, minPrice, maxPrice),
                        Place.read(after)));
    }

    @GetMapping("/broadcasts")
    ApiResponse<List<FoundBroadcast>> broadcasts(
            @RequestParam("q") String sentence,
            @RequestParam MultiValueMap<String, String> params) {
        return ApiResponse.ok(service.broadcasts(said(sentence, params)));
    }

    /** {@code more}를 목록으로 받으면 "흰색, 검은색"처럼 쉼표가 든 말을 둘로 자른다. */
    private static Said said(String sentence, MultiValueMap<String, String> params) {
        return Said.read(sentence, params.getOrDefault("more", List.of()));
    }

    record Choice(@NotNull Long broadcastId) {}

    @PostMapping("/{id}/choice")
    ApiResponse<Void> choose(@PathVariable UUID id, @Valid @RequestBody Choice choice) {
        service.choose(id, choice.broadcastId());
        return ApiResponse.ok();
    }
}
