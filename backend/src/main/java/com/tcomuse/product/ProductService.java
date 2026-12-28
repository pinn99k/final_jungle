package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.SearchVocabulary;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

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
     * @param photos 첫 장이 목록에 보이는 대표 사진이다
     */
    MyProductResponse add(long companyId, ProductRequest product, List<byte[]> photos) {
        requirePhotos(photos);
        vocabulary.requireKind(product.kindId());
        ProductForm form = forms.of(product.kindId());
        form.requireOptions(product.options());
        ProductDetails details = ProductDetails.of(form.tidy(product.details()));
        List<String> colors =
                vocabulary.colorsIn(
                        product.options().stream()
                                .map(ProductOption::color)
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList());
        List<String> tags = vocabulary.canonicalTags(product.tags());
        List<String> imageUrls = photos.stream().map(this::save).toList();
        MyProductResponse added =
                products.add(companyId, product, details, colors, tags, imageUrls);
        learn(tags);
        return added;
    }

    private static void requirePhotos(List<byte[]> photos) {
        if (photos.size() > MAX_IMAGES) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "사진은 %d장까지 올릴 수 있습니다.".formatted(MAX_IMAGES));
        }
        if (photos.stream().anyMatch(photo -> photo.length > MAX_IMAGE_BYTES)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "사진이 너무 큽니다.");
        }
        if (photos.isEmpty() || !photos.stream().allMatch(ProductService::isJpeg)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "JPEG 사진만 올릴 수 있습니다.");
        }
    }

    private String save(byte[] photo) {
        UUID id = UUID.randomUUID();
        images.save(id, photo);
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
    private static boolean isJpeg(byte[] image) {
        return image.length > 3
                && (image[0] & 0xFF) == 0xFF
                && (image[1] & 0xFF) == 0xD8
                && (image[2] & 0xFF) == 0xFF;
    }
}
