package com.tcomuse.speech;

import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** SecurityConfig가 운영 주소 아래 요청을 운영자에게만 허용한다. */
@RestController
@RequestMapping("/api/admin/speech-settings")
class AdminSpeechController {
    private final SpeechSettings settings;

    AdminSpeechController(SpeechSettings settings) {
        this.settings = settings;
    }

    record Change(@NotNull Boolean enabled) {}

    @GetMapping
    ApiResponse<SpeechSettings.State> get() {
        return ApiResponse.ok(settings.current());
    }

    @PostMapping
    ApiResponse<SpeechSettings.State> change(@Valid @RequestBody Change request) {
        return ApiResponse.ok(settings.change(request.enabled()));
    }
}
