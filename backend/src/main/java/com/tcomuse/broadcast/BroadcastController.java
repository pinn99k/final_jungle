package com.tcomuse.broadcast;

import com.tcomuse.auth.LoginMember;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.BroadcastEventStore.CurrentProduct;
import com.tcomuse.broadcast.BroadcastQuery.MineRow;
import com.tcomuse.broadcast.BroadcastResponses.Detail;
import com.tcomuse.broadcast.BroadcastResponses.Ended;
import com.tcomuse.broadcast.BroadcastResponses.LiveItem;
import com.tcomuse.broadcast.BroadcastResponses.Report;
import com.tcomuse.broadcast.BroadcastResponses.Started;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/broadcasts")
class BroadcastController {

    private final BroadcastService service;

    BroadcastController(BroadcastService service) {
        this.service = service;
    }

    record EntryRequest(@NotNull(message = "visitorId가 필요합니다.") UUID visitorId) {}

    record ProductRequest(@NotNull(message = "productId가 필요합니다.") Long productId) {}

    @GetMapping
    ApiResponse<List<LiveItem>> live() {
        return ApiResponse.ok(service.live());
    }

    @GetMapping("/mine")
    ApiResponse<List<MineRow>> mine(@AuthenticationPrincipal LoginMember member) {
        return ApiResponse.ok(service.mine(member.getId()));
    }

    @GetMapping("/{id}")
    ApiResponse<Detail> get(@PathVariable long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/{id}/entries")
    ApiResponse<Void> enter(
            @PathVariable long id,
            @Valid @RequestBody EntryRequest request,
            @AuthenticationPrincipal LoginMember member) {
        service.enter(id, request.visitorId(), member == null ? null : member.getId());
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/start")
    ApiResponse<Started> start(@PathVariable long id, @AuthenticationPrincipal LoginMember host) {
        return ApiResponse.ok(service.start(id, host.getId()));
    }

    @PostMapping("/{id}/current-product")
    ApiResponse<CurrentProduct> changeProduct(
            @PathVariable long id,
            @Valid @RequestBody ProductRequest request,
            @AuthenticationPrincipal LoginMember host) {
        return ApiResponse.ok(service.changeProduct(id, host.getId(), request.productId()));
    }

    @PostMapping("/{id}/end")
    ApiResponse<Ended> end(@PathVariable long id, @AuthenticationPrincipal LoginMember host) {
        return ApiResponse.ok(service.end(id, host.getId()));
    }

    @GetMapping("/{id}/report")
    ApiResponse<Report> report(@PathVariable long id, @AuthenticationPrincipal LoginMember member) {
        return ApiResponse.ok(service.report(id, member.getId(), member.getRole() == Role.ADMIN));
    }
}
