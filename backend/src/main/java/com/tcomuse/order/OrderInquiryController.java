package com.tcomuse.order;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OrderInquiryController {
    private static final String PATH = "/api/orders/{id}/inquiries/{companyId}";
    private final OrderInquiryService service;

    OrderInquiryController(OrderInquiryService service) {
        this.service = service;
    }

    record Write(
            @NotBlank @Size(max = 1000) @Pattern(regexp = "[^\\x00]*") String body,
            @NotNull @PositiveOrZero Long lastMessageId,
            @NotNull Boolean startNew) {}

    @GetMapping(PATH)
    ApiResponse<OrderInquiryService.Conversation> read(
            CurrentMember me, @PathVariable long id, @PathVariable long companyId) {
        return ApiResponse.ok(service.read(me, id, companyId));
    }

    @PostMapping(PATH)
    ApiResponse<Void> write(
            CurrentMember me,
            @PathVariable long id,
            @PathVariable long companyId,
            @Valid @RequestBody Write request) {
        service.write(me, id, companyId, request);
        return ApiResponse.ok();
    }

    @GetMapping("/api/seller/order-inquiries")
    ApiResponse<OrderInquiryService.Page> inbox(
            CurrentMember me, @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before) {
        return ApiResponse.ok(service.inbox(me, before));
    }
}
