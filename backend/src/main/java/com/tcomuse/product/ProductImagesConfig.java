package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** 사진을 둘 곳을 고른다. 버킷 이름이 있으면 S3(docs/adr.md #167), 내 컴퓨터에서는 임시 폴더다. */
@Configuration
class ProductImagesConfig {

    @Bean
    ProductImages productImages(
            @Value("${app.product-images.bucket}") String bucket,
            @Value("${app.product-images.region}") String region,
            Environment environment) {
        if (!bucket.isBlank()) {
            return new S3ProductImages(S3ProductImages.connect(region), bucket);
        }
        if (environment.acceptsProfiles(Profiles.of("local"))) {
            return new LocalProductImages(
                    Path.of(System.getProperty("java.io.tmpdir"), "tcomuse-product-images"));
        }
        return new NoProductImages();
    }

    /** 배포한 서버에 버킷 이름이 없다. 컨테이너에 저장하면 배포할 때 사라지므로 올리기를 막는다. */
    private static class NoProductImages implements ProductImages {

        @Override
        public void save(UUID id, byte[] jpeg) {
            throw new BusinessException(ErrorCode.IMAGE_UNAVAILABLE, "사진 저장소가 아직 준비되지 않았습니다.");
        }

        @Override
        public void delete(List<UUID> ids) {}

        @Override
        public Optional<byte[]> find(UUID id) {
            return Optional.empty();
        }
    }
}
