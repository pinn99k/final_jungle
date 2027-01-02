package com.tcomuse.order;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seller/orders")
class SellerOrderController {
    private final SellerOrderService service;

    SellerOrderController(SellerOrderService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<SellerOrder.Page> list(
            CurrentMember me,
            @RequestParam(defaultValue = "NEW") SellerOrder.Status status,
            @RequestParam(defaultValue = "" + Long.MAX_VALUE) long before) {
        return ApiResponse.ok(service.list(me.id(), status, before));
    }

    @GetMapping("/{id}")
    ApiResponse<SellerOrder> detail(CurrentMember me, @PathVariable long id) {
        return ApiResponse.ok(service.detail(me.id(), id));
    }

    @PutMapping("/{id}/prepare")
    ApiResponse<SellerOrder> prepare(CurrentMember me, @PathVariable long id) {
        return ApiResponse.ok(service.prepare(me.id(), id));
    }

    @PutMapping("/{id}/shipment")
    ApiResponse<SellerOrder> ship(
            CurrentMember me, @PathVariable long id, @Valid @RequestBody ShipmentRequest request) {
        return ApiResponse.ok(service.ship(me.id(), id, request));
    }
}
