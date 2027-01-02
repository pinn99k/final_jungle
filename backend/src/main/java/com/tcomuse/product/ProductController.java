package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import com.tcomuse.search.SearchVocabulary;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/products")
class ProductController {

    /** 한 줄에 2개, 3개, 5개를 놓는 화면 모두에서 마지막 줄이 꽉 찬다. */
    static final int PAGE_SIZE = 30;

    private final ProductStore products;
    private final ProductCatalogQuery catalog;
    private final ProductService service;
    private final ProductImages images;
    private final ProductModelPreview preview;
    private final PresenterVoice voice;
    private final SearchVocabulary vocabulary;
    private final TagSuggestionService suggestions;
    private final ProductForms forms;
    private final ProductChangeService changes;

    ProductController(
            ProductStore products,
            ProductCatalogQuery catalog,
            ProductService service,
            ProductImages images,
            ProductModelPreview preview,
            PresenterVoice voice,
            SearchVocabulary vocabulary,
            TagSuggestionService suggestions,
            ProductForms forms,
            ProductChangeService changes) {
        this.products = products;
        this.catalog = catalog;
        this.service = service;
        this.images = images;
        this.preview = preview;
        this.voice = voice;
        this.vocabulary = vocabulary;
        this.suggestions = suggestions;
        this.forms = forms;
        this.changes = changes;
    }

    /** {@code before}를 보내지 않으면 맨 앞부터다. 카테고리와 종류를 고르지 않으면 종류를 적지 않은 상품도 나온다. */
    @GetMapping
    ApiResponse<ProductPageResponse> list(
            ProductFilter filter,
            @RequestParam(defaultValue = "NEWEST") ProductSort sort,
            @RequestParam(required = false) String before) {
        ProductPlace after =
                before == null ? ProductPlace.startOf(sort) : ProductPlace.read(before);
        return ApiResponse.ok(
                ProductPageResponse.of(
                        catalog.find(filter, sort, after, PAGE_SIZE + 1), PAGE_SIZE));
    }

    @GetMapping("/kinds")
    ApiResponse<List<ProductKindResponse>> kinds() {
        return ApiResponse.ok(catalog.findKinds());
    }

    @GetMapping("/{id}")
    ApiResponse<ProductDetailResponse> detail(@PathVariable long id) {
        return ApiResponse.ok(
                catalog.find(id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "없는 상품입니다.")));
    }

    @GetMapping("/mine")
    ApiResponse<List<MyProductResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(products.findAll(me.id()));
    }

    @GetMapping("/mine/{id}")
    ApiResponse<MyProductDetailResponse> myProduct(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(changes.find(me.id(), id));
    }

    /** 올린 뒤에 바꿀 수 있는 것은 가격과 재고뿐이다. */
    @PatchMapping("/mine/{id}")
    ApiResponse<MyProductDetailResponse> change(
            @PathVariable long id,
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestBody ProductChangeRequest asked,
            CurrentMember me) {
        return ApiResponse.ok(changes.change(me.id(), id, requestId, asked));
    }

    @GetMapping("/choices")
    ApiResponse<SearchVocabulary.Choices> choices() {
        return ApiResponse.ok(vocabulary.choices());
    }

    /** 고른 종류의 상품을 올릴 때 더 묻는 것. 목록에 없는 상품이면 종류를 보내지 않는다. */
    @GetMapping("/form")
    ApiResponse<ProductForm> form(@RequestParam(required = false) Long kindId) {
        return ApiResponse.ok(forms.of(kindId));
    }

    /** 고른 종류에 많이 다는 태그. */
    @GetMapping("/popular-tags")
    ApiResponse<List<String>> popularTags(@RequestParam long kindId) {
        return ApiResponse.ok(suggestions.popular(kindId));
    }

    @PostMapping
    ResponseEntity<ApiResponse<?>> add(
            @RequestHeader("Idempotency-Key") UUID requestId,
            @Valid @RequestPart("product") ProductRequest product,
            @RequestPart("images") List<MultipartFile> images,
            @RequestPart(value = "model", required = false) List<MultipartFile> models,
            CurrentMember me) {
        var upload =
                service.add(
                        me.id(), requestId, product, images, models == null ? List.of() : models);
        if (upload.receipt() != null)
            return ResponseEntity.accepted().body(ApiResponse.ok(upload.receipt()));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(upload.product()));
    }

    @PostMapping("/model-preview")
    ApiResponse<ProductModelPreview.Result> preview(
            @RequestPart("images") List<MultipartFile> photos,
            @RequestParam(defaultValue = "false") boolean silhouette) {
        return ApiResponse.ok(preview.generate(photos, silhouette));
    }

    @PutMapping("/{id}/model")
    ApiResponse<Void> attachModel(
            @PathVariable long id,
            @RequestPart("model") List<MultipartFile> models,
            CurrentMember me) {
        service.attachModel(id, me.id(), models);
        return ApiResponse.ok();
    }

    @PostMapping("/presenter-voice")
    ApiResponse<PresenterVoice.Result> presenterVoice(@RequestBody PresenterVoice.Line line) {
        return ApiResponse.ok(voice.generate(line));
    }

    /** 저장하는 것이 없다. 올리기 전에 몇 번이든 물을 수 있다. */
    @PostMapping("/tag-suggestions")
    ApiResponse<TagSuggestionResponse> suggestTags(@Valid @RequestBody ProductText product) {
        return ApiResponse.ok(suggestions.readFrom(product));
    }

    /** 사진도 공개 상태를 확인한 뒤에만 재사용하고, 3D는 방송 종료 뒤 재사용하지 않는다. */
    @GetMapping("/images/{id}")
    ResponseEntity<byte[]> image(
            @PathVariable UUID id,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) Long broadcastId,
            Optional<CurrentMember> me,
            WebRequest request) {
        if ("glb".equals(format)) {
            byte[] model = service.model(id, broadcastId, me.map(CurrentMember::id).orElse(null));
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(ProductFile.model(id).contentType()))
                    .cacheControl(CacheControl.noStore())
                    .body(model);
        }
        if (!service.published(id)) throw new BusinessException(ErrorCode.NOT_FOUND);
        String tag = "\"" + id + "\"";
        if (request.checkNotModified(tag)) return null;
        byte[] jpeg =
                images.find(ProductFile.photo(id))
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "사진을 찾을 수 없습니다."));
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.maxAge(Duration.ZERO).cachePrivate().mustRevalidate())
                .eTag(tag)
                .body(jpeg);
    }
}
