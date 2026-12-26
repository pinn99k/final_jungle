package com.tcomuse.order;

import com.tcomuse.auth.LoginMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OrderController {

    private final OrderService service;

    OrderController(OrderService service) {
        this.service = service;
    }

    record OrderRequest(
            Long broadcastId,
            @NotNull(message = "살 것이 없습니다.")
                    @Size(min = 1, max = 20, message = "한 번에 20가지까지 살 수 있습니다.")
                    List<@Valid @NotNull OrderItemRequest> items) {}

    record OrderItemRequest(
            @NotNull(message = "optionId가 필요합니다.") Long optionId,
            @Min(value = 1, message = "1개부터 살 수 있습니다.")
                    @Max(value = 99, message = "99개까지 살 수 있습니다.")
                    int quantity,
            @NotNull(message = "본 가격이 필요합니다.") Integer unitPrice) {}

    record OrderResponse(long orderId, int totalAmount, Instant orderedAt) {}

    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<OrderResponse> create(
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody OrderRequest request,
            @AuthenticationPrincipal LoginMember buyer) {
        return ApiResponse.ok(service.create(buyer.getId(), requestId, request));
    }
}
