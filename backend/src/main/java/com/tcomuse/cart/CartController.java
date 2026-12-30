package com.tcomuse.cart;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 바꾸는 요청도 모두 바뀐 장바구니 전체를 답한다. 화면이 다시 읽지 않아도 된다. */
@RestController
@RequestMapping("/api/cart")
class CartController {

    private final CartService service;

    CartController(CartService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<CartResponse> get(CurrentMember me) {
        return ApiResponse.ok(service.get(me.id()));
    }

    @PostMapping
    ApiResponse<CartResponse> add(@Valid @RequestBody CartRequest.Add request, CurrentMember me) {
        return ApiResponse.ok(service.add(me.id(), request));
    }

    @PutMapping("/{optionId}")
    ApiResponse<CartResponse> change(
            @PathVariable long optionId,
            @Valid @RequestBody CartRequest.Change request,
            CurrentMember me) {
        return ApiResponse.ok(service.change(me.id(), optionId, request.quantity()));
    }

    @DeleteMapping("/{optionId}")
    ApiResponse<CartResponse> remove(@PathVariable long optionId, CurrentMember me) {
        return ApiResponse.ok(service.remove(me.id(), optionId));
    }
}
