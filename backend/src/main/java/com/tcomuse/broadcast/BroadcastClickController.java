package com.tcomuse.broadcast;

import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts/{id}/clicks")
class BroadcastClickController {

    private final BroadcastClickService service;

    BroadcastClickController(BroadcastClickService service) {
        this.service = service;
    }

    /** 이름이 표의 {@code type}에 그대로 들어간다. 더할 때는 표의 제약(CHECK)도 함께 고친다. */
    enum Type {
        PRODUCT_CLICKED,
        SCENE_VIEWED
    }

    record Click(
            @NotNull UUID clickId,
            @NotNull UUID visitorId,
            @NotNull Type type,
            @NotNull Long productId) {}

    @PostMapping
    ApiResponse<Void> add(@PathVariable long id, @Valid @RequestBody Click click) {
        service.add(id, click);
        return ApiResponse.ok();
    }
}
