package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 시험 시나리오 화면(R-1005). 누가 할 수 있는지는 {@link AiTrialService}가 확인한다. */
@RestController
@RequestMapping("/api/ai-trials")
class AiTrialController {

    record Start(@NotNull List<@NotNull Long> productIds) {}

    record Event(@NotNull AiTestEventService.Kind kind, Long productId) {}

    record Stocks(@NotNull List<AiTrialStock.@NotNull Stock> stocks) {}

    private final AiTrialService service;

    AiTrialController(AiTrialService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<AiTrialService.View> view(CurrentMember me) {
        return ApiResponse.ok(service.view(me));
    }

    @PostMapping
    ApiResponse<AiTrialService.View> start(@Valid @RequestBody Start request, CurrentMember me) {
        service.start(me, request.productIds());
        return ApiResponse.ok(service.view(me));
    }

    @DeleteMapping("/{id}")
    ApiResponse<AiTrialService.View> stop(@PathVariable long id, CurrentMember me) {
        service.stop(me, id);
        return ApiResponse.ok(service.view(me));
    }

    @PostMapping("/{id}/events")
    ApiResponse<AiTestEventService.Sent> send(
            @PathVariable long id, @Valid @RequestBody Event request, CurrentMember me) {
        return ApiResponse.ok(
                service.send(me, id, request.kind(), request.productId(), Instant.now()));
    }

    @PostMapping("/{id}/stocks")
    ApiResponse<Void> change(
            @PathVariable long id, @Valid @RequestBody Stocks request, CurrentMember me) {
        service.change(me, id, request.stocks());
        return ApiResponse.ok();
    }
}
