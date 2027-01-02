package com.tcomuse.inquiry;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.io.InputStream;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/seller/inquiries")
class VoiceController {
    private final VoiceService service;

    VoiceController(VoiceService service) {
        this.service = service;
    }

    record Availability(boolean enabled) {}

    record Draft(String draft) {}

    @GetMapping("/voice")
    ApiResponse<Availability> available(
            CurrentMember me, @RequestParam(required = false) Long inquiryId) {
        return ApiResponse.ok(
                new Availability(inquiryId != null && service.available(me.id(), inquiryId)));
    }

    @PostMapping(value = "/{id}/voice", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ApiResponse<Draft> draft(CurrentMember me, @PathVariable long id, InputStream pcm) {
        return ApiResponse.ok(new Draft(service.draft(me.id(), id, pcm)));
    }
}
