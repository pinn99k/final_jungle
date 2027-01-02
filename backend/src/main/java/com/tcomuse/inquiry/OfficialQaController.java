package com.tcomuse.inquiry;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.inquiry.OfficialQaStore.Qa;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class OfficialQaController {
    private final OfficialQaService service;

    OfficialQaController(OfficialQaService service) {
        this.service = service;
    }

    record Draft(
            @NotBlank @Size(max = 200) String question,
            @NotBlank @Size(max = 500) String answer,
            @AssertTrue(message = "공개할 내용을 확인해 주세요.") boolean confirmed,
            @Positive Long revision) {}

    @GetMapping("/products/{productId}/qas")
    ApiResponse<List<Qa>> list(@PathVariable long productId) {
        return ApiResponse.ok(service.list(productId));
    }

    @PostMapping("/seller/inquiries/{id}/qa")
    ApiResponse<Qa> add(CurrentMember me, @PathVariable long id, @Valid @RequestBody Draft draft) {
        return ApiResponse.ok(service.publish(me.id(), id, draft));
    }

    @PutMapping("/seller/products/{productId}/qas/{id}")
    ApiResponse<Qa> edit(
            CurrentMember me,
            @PathVariable long productId,
            @PathVariable long id,
            @Valid @RequestBody Draft draft) {
        return ApiResponse.ok(service.edit(me.id(), productId, id, draft));
    }

    @DeleteMapping("/seller/products/{productId}/qas/{id}")
    ApiResponse<Void> delete(
            CurrentMember me,
            @PathVariable long productId,
            @PathVariable long id,
            @RequestParam long revision) {
        service.delete(me.id(), productId, id, revision);
        return ApiResponse.ok();
    }
}
