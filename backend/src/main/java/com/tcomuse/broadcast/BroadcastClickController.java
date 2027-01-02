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
    private final ModelReactions models;

    BroadcastClickController(BroadcastClickService service, ModelReactions models) {
        this.models = models;
        this.service = service;
    }

    /** 앞의 두 종류만 표에 저장한다. 3D 반응은 방송 중에만 메모리에서 센다. */
    enum Type {
        PRODUCT_CLICKED,
        SCENE_VIEWED,
        MODEL_FRONT,
        MODEL_RIGHT,
        MODEL_BACK,
        MODEL_LEFT,
        MODEL_ZOOM
    }

    record Click(
            @NotNull UUID clickId,
            @NotNull UUID visitorId,
            @NotNull Type type,
            @NotNull Long productId) {}

    @PostMapping
    ApiResponse<Void> add(@PathVariable long id, @Valid @RequestBody Click click) {
        switch (click.type()) {
            case PRODUCT_CLICKED, SCENE_VIEWED -> service.add(id, click);
            case MODEL_FRONT, MODEL_RIGHT, MODEL_BACK, MODEL_LEFT, MODEL_ZOOM ->
                    models.add(id, click);
        }
        return ApiResponse.ok();
    }
}
