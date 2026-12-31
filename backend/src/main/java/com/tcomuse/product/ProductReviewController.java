package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProductReviewController {
    enum Decision {
        APPROVE,
        REJECT
    }

    record Request(@NotNull Decision decision, @Size(max = 300) String reason) {}

    private final ProductService service;
    private final ProductSubmissions submissions;
    private final ProductImages images;

    ProductReviewController(
            ProductService service, ProductSubmissions submissions, ProductImages images) {
        this.service = service;
        this.submissions = submissions;
        this.images = images;
    }

    @GetMapping("/api/products/mine/submissions")
    ApiResponse<List<ProductSubmissions.Receipt>> mine(CurrentMember me) {
        return ApiResponse.ok(submissions.mine(me.id()));
    }

    @GetMapping("/api/admin/product-submissions")
    ApiResponse<List<ProductSubmissions.Review>> waiting() {
        return ApiResponse.ok(submissions.waiting());
    }

    @GetMapping("/api/admin/product-submissions/{id}/images/{index}")
    ResponseEntity<byte[]> photo(@PathVariable long id, @PathVariable int index) {
        byte[] bytes =
                images.find(submissions.photo(id, index))
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_JPEG)
                .body(bytes);
    }

    @PostMapping("/api/admin/product-submissions/{id}")
    ApiResponse<Void> decide(
            @PathVariable long id, @RequestBody @Valid Request request, CurrentMember me) {
        service.decide(id, me.id(), request.decision() == Decision.APPROVE, request.reason());
        return ApiResponse.ok();
    }
}
