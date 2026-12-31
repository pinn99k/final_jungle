package com.tcomuse.order;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code id}는 주문하기의 답에 든 {@code payment.id}이고, 토스에는 주문 번호로 보낸다. */
@RestController
@RequestMapping("/api/payments/{id}")
class PaymentController {

    private final PaymentService service;

    PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping("/confirm")
    ApiResponse<OrderResponse> confirm(
            @PathVariable UUID id, @Valid @RequestBody ConfirmRequest request, CurrentMember me) {
        return ApiResponse.ok(service.confirm(me.id(), id, request.paymentKey(), request.amount()));
    }

    @PostMapping("/abandon")
    ApiResponse<Void> abandon(@PathVariable UUID id, CurrentMember me) {
        service.abandon(me.id(), id);
        return ApiResponse.ok();
    }
}
