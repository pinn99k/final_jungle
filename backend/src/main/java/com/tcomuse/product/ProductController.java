package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.search.SearchVocabulary;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/products")
class ProductController {

    private final ProductStore products;
    private final ProductService service;
    private final ProductImages images;
    private final SearchVocabulary vocabulary;

    ProductController(
            ProductStore products,
            ProductService service,
            ProductImages images,
            SearchVocabulary vocabulary) {
        this.products = products;
        this.service = service;
        this.images = images;
        this.vocabulary = vocabulary;
    }

    @GetMapping("/mine")
    ApiResponse<List<MyProductResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(products.findAll(me.id()));
    }

    @GetMapping("/choices")
    ApiResponse<SearchVocabulary.Choices> choices() {
        return ApiResponse.ok(vocabulary.choices());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<MyProductResponse> add(
            @Valid @RequestPart("product") ProductRequest product,
            @RequestPart("image") MultipartFile image,
            CurrentMember me)
            throws IOException {
        return ApiResponse.ok(service.add(me.id(), product, image.getBytes()));
    }

    /** 봉투에 담지 않고 사진 그대로 준다. 번호마다 사진이 바뀌지 않아 브라우저가 1년 동안 다시 묻지 않게 한다. */
    @GetMapping("/images/{id}")
    ResponseEntity<byte[]> image(@PathVariable UUID id) {
        byte[] jpeg =
                images.find(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "사진을 찾을 수 없습니다."));
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(jpeg);
    }
}
