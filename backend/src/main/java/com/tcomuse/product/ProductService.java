package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.product.ProductStore.AddedBefore;
import com.tcomuse.search.SearchVocabulary;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** 기업이 상품을 올린다(R-801). */
@Service
class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    /** 화면이 사진을 줄여서 보내므로 넉넉하다. 더 큰 요청은 application.yml의 한도에서 먼저 막힌다. */
    static final int MAX_IMAGE_BYTES = 1024 * 1024;

    /** 대표 사진 한 장과 더 보여 줄 사진 아홉 장. 스마트스토어와 쿠팡도 같다. */
    static final int MAX_IMAGES = 10;

    private final ProductStore products;
    private final ProductImages images;
    private final SearchVocabulary vocabulary;
    private final ProductForms forms;

    ProductService(
            ProductStore products,
            ProductImages images,
            SearchVocabulary vocabulary,
            ProductForms forms) {
        this.products = products;
        this.images = images;
        this.vocabulary = vocabulary;
        this.forms = forms;
    }

    /**
     * 사진을 먼저 저장한다. 거꾸로 하면 사진 없는 상품이 생길 수 있다. 상품을 저장하지 못하면 쓰지 않는 사진이 남지만 보이는 곳은 없다. S3를 기다리는 동안 DB
     * 커넥션을 잡지 않게 트랜잭션은 저장할 때만 연다.
     *
     * @param requestId 화면이 만든 번호. 답을 못 받아 같은 번호로 다시 보내면 새로 만들지 않고 처음의 답을 준다
     * @param photos 첫 장이 목록에 보이는 대표 사진이다
     */
    MyProductResponse add(
            long companyId, UUID requestId, ProductRequest written, List<MultipartFile> photos) {
        requirePhotos(photos);
        ProductToAdd product = check(written);
        Optional<AddedBefore> earlier = products.findAdded(companyId, requestId, product);
        if (earlier.isPresent()) {
            return sameAnswer(earlier.get());
        }
        List<String> imageUrls = photos.stream().map(this::save).toList();
        Optional<MyProductResponse> added = products.add(companyId, requestId, product, imageUrls);
        if (added.isEmpty()) {
            return sameAnswer(products.findAdded(companyId, requestId, product).orElseThrow());
        }
        learn(product.tags());
        return added.get();
    }

    private ProductToAdd check(ProductRequest written) {
        if ((written.name() + written.description()).indexOf('\0') >= 0) {
            // PostgreSQL의 글자에는 NUL을 담지 못한다.
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이름이나 설명에 저장할 수 없는 글자가 있습니다.");
        }
        vocabulary.requireKind(written.kindId());
        ProductForm form = forms.of(written.kindId());
        form.requireOptions(written.options());
        ProductDetails details = ProductDetails.of(form.tidy(written.details()));
        List<String> colors =
                vocabulary.colorsIn(
                        written.options().stream()
                                .map(ProductOption::color)
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList());
        return ProductToAdd.of(written, details, colors, vocabulary.canonicalTags(written.tags()));
    }

    private static MyProductResponse sameAnswer(AddedBefore earlier) {
        if (!earlier.same()) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return earlier.product();
    }

    private static void requirePhotos(List<MultipartFile> photos) {
        if (photos.size() > MAX_IMAGES) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "사진은 %d장까지 올릴 수 있습니다.".formatted(MAX_IMAGES));
        }
        if (photos.stream().anyMatch(photo -> photo.getSize() > MAX_IMAGE_BYTES)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "사진이 너무 큽니다.");
        }
        if (photos.isEmpty() || !photos.stream().allMatch(ProductService::isJpeg)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "JPEG 사진만 올릴 수 있습니다.");
        }
    }

    /** 저장할 때 한 장씩만 읽는다. 열 장을 한꺼번에 들고 있으면 여럿이 함께 올릴 때 메모리가 모자란다. */
    private static byte[] read(MultipartFile photo) {
        try {
            return photo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String save(MultipartFile photo) {
        UUID id = UUID.randomUUID();
        images.save(id, read(photo));
        return "/api/products/images/" + id;
    }

    // 상품은 이미 저장됐다. 여기서 오류로 답하면 기업이 다시 눌러 같은 상품이 두 개가 된다.
    private void learn(List<String> tags) {
        try {
            vocabulary.learn(tags);
        } catch (DataAccessException e) {
            // 남은 태그는 다음에 그 태그를 단 상품이 올라올 때 다시 올린다.
            log.error("태그 {}개를 사전에 올리다 멈췄다", tags.size(), e);
        }
    }

    // 보낸 쪽이 적은 파일 종류는 믿지 않는다.
    private static boolean isJpeg(MultipartFile photo) {
        byte[] image;
        try (InputStream file = photo.getInputStream()) {
            image = file.readNBytes(4);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return image.length > 3
                && (image[0] & 0xFF) == 0xFF
                && (image[1] & 0xFF) == 0xD8
                && (image[2] & 0xFF) == 0xFF;
    }
}
