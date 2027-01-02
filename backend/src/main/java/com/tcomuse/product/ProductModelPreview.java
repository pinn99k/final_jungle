package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** 사진과 생성 결과를 등록 전에 저장하지 않는다. */
@Service
class ProductModelPreview {
    private final ProductPreviewClient client;

    ProductModelPreview(ProductPreviewClient client) {
        this.client = client;
    }

    record Result(byte[] model) {}

    Result generate(List<MultipartFile> photos) {
        return generate(photos, false);
    }

    Result generate(List<MultipartFile> photos, boolean silhouette) {
        if (photos.size() != 3 && photos.size() != 4) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "사진을 세 장 또는 네 장 올려 주세요.");
        }
        ProductService.requirePhotos(photos);
        var images = photos.stream().map(ProductService::read).toList();
        byte[] bytes =
                client.request(
                        ProductPreviewClient.Endpoint.MODEL,
                        silhouette
                                ? Map.of("images", images, "silhouette", true)
                                : Map.of("images", images));
        if (!ProductGlb.valid(bytes)) {
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
        return new Result(bytes);
    }
}
