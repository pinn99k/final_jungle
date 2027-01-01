package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
class ProductReviewController {
    // 숫자 0이 첫 enum 값인 승인으로 변환되면 잘못된 요청이 상품을 공개한다.
    record Request(
            @NotNull @Pattern(regexp = "APPROVE|REJECT") String decision,
            @Size(max = 300) String reason) {}

    record ActionRequest(
            @NotNull @Pattern(regexp = "HOLD|RESTORE|LIFT|KEEP") String decision,
            @Pattern(regexp = "MISLEADING|IMAGE_MISMATCH|PROHIBITED|OTHER") String category,
            @NotBlank @Size(max = 300) String reason,
            @NotNull @PositiveOrZero Long lastActionId) {}

    private final ProductReviewActions actions;
    private final ProductService service;
    private final ProductSubmissions submissions;
    private final ProductImages images;
    private final ProductCatalogQuery catalog;

    ProductReviewController(
            ProductService service,
            ProductSubmissions submissions,
            ProductImages images,
            ProductCatalogQuery catalog,
            ProductReviewActions actions) {
        this.actions = actions;
        this.service = service;
        this.submissions = submissions;
        this.images = images;
        this.catalog = catalog;
    }

    record HoldAppeal(@NotBlank @Size(max = 1000) String explanation) {}

    @PostMapping("/api/products/mine/holds/{actionId}/appeal")
    ResponseEntity<ApiResponse<Void>> appeal(
            @PathVariable long actionId,
            @Valid @RequestPart("appeal") HoldAppeal appeal,
            @RequestPart(value = "images", required = false) List<MultipartFile> photos,
            CurrentMember me) {
        actions.appeal(
                actionId, me.id(), appeal.explanation(), photos == null ? List.of() : photos);
        return ResponseEntity.accepted().body(ApiResponse.ok());
    }

    @GetMapping("/api/admin/product-holds/{actionId}/images/{index}")
    ResponseEntity<byte[]> evidence(@PathVariable long actionId, @PathVariable int index) {
        return image(actions.evidence(actionId, index));
    }

    @GetMapping("/api/products/mine/submissions")
    ApiResponse<ProductSubmissions.Receipts> mine(
            CurrentMember me, @RequestParam(required = false) Long before) {
        return ApiResponse.ok(submissions.mine(me.id(), before));
    }

    @GetMapping(value = "/api/admin/product-submissions", params = "page")
    ApiResponse<ProductSubmissions.WaitingPage> waitingPage(
            @RequestParam(defaultValue = "") String q,
            @RequestParam @Positive int page,
            @RequestParam(required = false) Long after) {
        if (after != null) throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        return ApiResponse.ok(submissions.waitingPage(q, page));
    }

    @GetMapping(value = "/api/admin/product-submissions", params = "!page")
    ApiResponse<List<ProductSubmissions.Review>> waiting(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") long after) {
        return ApiResponse.ok(submissions.waiting(q, after));
    }

    @GetMapping("/api/admin/product-submissions/history")
    ApiResponse<ProductSubmissions.History> history(
            @RequestParam ProductSubmissions.Result status,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) @Positive Integer page) {
        if (before != null && page != null) throw new BusinessException(ErrorCode.VALIDATION_ERROR);
        return ApiResponse.ok(submissions.history(status, q, before, page));
    }

    @GetMapping("/api/admin/product-submissions/{id}/actions")
    ApiResponse<ProductReviewActions.Page> actions(
            @PathVariable long id, @RequestParam(required = false) Long before) {
        return productActions(submissions.approvedProduct(id), before);
    }

    @GetMapping("/api/admin/products/{id}/actions")
    ApiResponse<ProductReviewActions.Page> productActions(
            @PathVariable long id, @RequestParam(required = false) Long before) {
        return ApiResponse.ok(actions.history(id, before));
    }

    @PostMapping("/api/admin/product-submissions/{id}/actions")
    ApiResponse<Void> change(
            @PathVariable long id, @RequestBody @Valid ActionRequest request, CurrentMember me) {
        return changeProduct(submissions.productForAction(id), request, me);
    }

    @PostMapping("/api/admin/products/{id}/actions")
    ApiResponse<Void> changeProduct(
            @PathVariable long id, @RequestBody @Valid ActionRequest request, CurrentMember me) {
        actions.change(
                id,
                me.id(),
                request.decision(),
                request.category(),
                request.reason(),
                request.lastActionId());
        return ApiResponse.ok();
    }

    @GetMapping("/api/admin/product-submissions/{id}/images/{index}")
    ResponseEntity<byte[]> photo(@PathVariable long id, @PathVariable int index) {
        return image(submissions.photo(id, index));
    }

    @GetMapping("/api/admin/product-submissions/{id}/product")
    ApiResponse<ProductCatalogQuery.Inspection> inspect(@PathVariable long id) {
        return inspectProduct(submissions.approvedProduct(id));
    }

    @GetMapping("/api/admin/products/{id}")
    ApiResponse<ProductCatalogQuery.Inspection> inspectProduct(@PathVariable long id) {
        return ApiResponse.ok(
                catalog.inspect(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
    }

    @GetMapping("/api/admin/product-submissions/{id}/product/images/{index}")
    ResponseEntity<byte[]> approvedPhoto(@PathVariable long id, @PathVariable int index) {
        return productPhoto(submissions.approvedProduct(id), index);
    }

    @GetMapping("/api/admin/products/{id}/images/{index}")
    ResponseEntity<byte[]> productPhoto(@PathVariable long id, @PathVariable int index) {
        return image(submissions.approvedPhoto(id, index));
    }

    private ResponseEntity<byte[]> image(UUID photo) {
        byte[] bytes =
                images.find(ProductFile.photo(photo))
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_JPEG)
                .body(bytes);
    }

    @PostMapping("/api/admin/product-submissions/{id}")
    ApiResponse<Void> decide(
            @PathVariable long id, @RequestBody @Valid Request request, CurrentMember me) {
        service.decide(id, me.id(), "APPROVE".equals(request.decision()), request.reason());
        return ApiResponse.ok();
    }
}
