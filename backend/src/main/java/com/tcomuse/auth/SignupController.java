package com.tcomuse.auth;

import com.tcomuse.global.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SignupController {

    private final SignupService service;

    SignupController(SignupService service) {
        this.service = service;
    }

    @PostMapping("/api/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<Void> signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http) {
        service.signup(request, http.getRemoteAddr());
        return ApiResponse.ok();
    }
}
