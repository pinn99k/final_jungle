package com.tcomuse.inquiry;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.inquiry.InquiryStore.Entry;
import com.tcomuse.inquiry.InquiryStore.Page;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class InquiryController {
    private final InquiryService service;

    InquiryController(InquiryService service) {
        this.service = service;
    }

    record Question(
            @NotNull UUID requestId,
            @Positive Long optionId,
            @NotBlank @Size(max = 200) String question,
            boolean isPublic,
            @Positive Long broadcastId) {}

    record Sent(long id) {}

    record Reply(
            @NotEmpty @Size(max = 30) List<@NotNull @Positive Long> inquiryIds,
            @NotBlank @Size(max = 500) String answer) {}

    @GetMapping("/products/{productId}/inquiries")
    ApiResponse<Page> product(
            @PathVariable long productId,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "false") boolean publicOnly,
            Optional<CurrentMember> me) {
        return ApiResponse.ok(
                service.product(
                        productId, cursor, publicOnly ? 0L : me.map(CurrentMember::id).orElse(0L)));
    }

    @PostMapping("/products/{productId}/inquiries")
    ApiResponse<Sent> send(
            @PathVariable long productId, @Valid @RequestBody Question body, CurrentMember me) {
        return ApiResponse.ok(new Sent(service.send(me.id(), productId, body)));
    }

    @GetMapping("/inquiries")
    ApiResponse<Page> mine(CurrentMember me, @RequestParam(required = false) Long cursor) {
        return ApiResponse.ok(service.mine(me.id(), cursor));
    }

    @GetMapping("/inquiries/{id}")
    ApiResponse<Entry> one(CurrentMember me, @PathVariable long id) {
        return ApiResponse.ok(service.one(me.id(), id));
    }

    @GetMapping("/seller/inquiries")
    ApiResponse<Page> inbox(
            CurrentMember me,
            @RequestParam(defaultValue = "false") boolean answered,
            @RequestParam(required = false) Long broadcastId,
            @RequestParam(required = false) Long cursor) {
        return ApiResponse.ok(service.inbox(me.id(), answered, cursor, broadcastId));
    }

    @PostMapping("/seller/inquiries/answers")
    ApiResponse<Void> answer(CurrentMember me, @Valid @RequestBody Reply body) {
        service.answer(me.id(), body);
        return ApiResponse.ok();
    }
}
