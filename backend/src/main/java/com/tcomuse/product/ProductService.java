package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.SearchVocabulary;
import java.util.List;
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

    private final ProductStore products;
    private final ProductImages images;
    private final SearchVocabulary vocabulary;

    ProductService(ProductStore products, ProductImages images, SearchVocabulary vocabulary) {
        this.products = products;
        this.images = images;
        this.vocabulary = vocabulary;
    }

    /**
     * 사진을 먼저 저장한다. 거꾸로 하면 사진 없는 상품이 생길 수 있다. 상품을 저장하지 못하면 쓰지 않는 사진이 남지만 보이는 곳은 없다. S3를 기다리는 동안 DB
     * 커넥션을 잡지 않게 트랜잭션은 저장할 때만 연다.
     */
    MyProductResponse add(long companyId, ProductRequest product, byte[] image) {
        if (image.length > MAX_IMAGE_BYTES) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "사진이 너무 큽니다.");
        }
        if (!isJpeg(image)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "JPEG 사진만 올릴 수 있습니다.");
        }
        vocabulary.requireChoice(product.kindId(), product.color());
        List<String> tags = vocabulary.canonicalTags(product.tags());
        UUID imageId = UUID.randomUUID();
        images.save(imageId, image);
        MyProductResponse added =
                products.add(companyId, product, tags, "/api/products/images/" + imageId);
        learn(tags);
        return added;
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
