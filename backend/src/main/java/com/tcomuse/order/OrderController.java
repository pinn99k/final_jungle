package com.tcomuse.order;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
class OrderController {

    private final OrderService service;
    private final PaymentService payments;

    OrderController(OrderService service, PaymentService payments) {
        this.service = service;
        this.payments = payments;
    }

    /** {@code before}를 보내지 않으면 가장 최근 것부터다. */
    @GetMapping
    ApiResponse<MyOrderPageResponse> mine(
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before, CurrentMember me) {
        return ApiResponse.ok(service.findMine(me.id(), before));
    }

    @GetMapping("/{id}")
    ApiResponse<MyOrderResponse> detail(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.findMyOrder(me.id(), id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<OrderResponse> create(
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody OrderRequest request,
            CurrentMember me) {
        return ApiResponse.ok(service.create(me.id(), requestId, request));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<MyOrderResponse> cancel(
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody CancelRequest request,
            CurrentMember me) {
        return ApiResponse.ok(payments.cancel(me.id(), id, requestId, request));
    }
}
