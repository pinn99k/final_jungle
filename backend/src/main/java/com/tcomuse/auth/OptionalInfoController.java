package com.tcomuse.auth;

import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/me/optional-info")
class OptionalInfoController {

    private final OptionalInfoService service;

    OptionalInfoController(OptionalInfoService service) {
        this.service = service;
    }

    /** 동의하지 않았으면 {@code null}이다. */
    @GetMapping
    ApiResponse<OptionalInfoResponse> get(CurrentMember me) {
        return ApiResponse.ok(service.find(me.id()).orElse(null));
    }

    @PostMapping
    ApiResponse<Void> agree(@Valid @RequestBody OptionalInfoRequest request, CurrentMember me) {
        service.agree(me.id(), request);
        return ApiResponse.ok();
    }

    @PutMapping
    ApiResponse<Void> edit(@Valid @RequestBody OptionalInfoEdit edit, CurrentMember me) {
        service.edit(me.id(), edit);
        return ApiResponse.ok();
    }

    @DeleteMapping
    ApiResponse<Void> withdraw(CurrentMember me) {
        service.withdraw(me.id());
        return ApiResponse.ok();
    }
}
