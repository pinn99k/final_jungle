package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** 비공개 S3 버킷(docs/adr.md #167). AWS 권한은 서버의 IAM 역할에서 저절로 받는다. */
class S3ProductImages implements ProductImages, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(S3ProductImages.class);

    // 한 장을 기다리는 시간. 화면은 사진을 읽을 때 10초, 상품을 올릴 때 60초를 기다린다.
    private static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration ATTEMPT_TIMEOUT = Duration.ofSeconds(4);

    private final S3Client s3;
    private final String bucket;

    S3ProductImages(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    static S3Client connect(String region) {
        return S3Client.builder()
                .region(Region.of(region))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration(config ->
                        config.apiCallTimeout(TOTAL_TIMEOUT).apiCallAttemptTimeout(ATTEMPT_TIMEOUT))
                .build();
    }

    @Override
    public void save(ProductFile id, byte[] bytes) {
        PutObjectRequest request =
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key(id))
                        .contentType(id.contentType())
                        .build();
        try {
            s3.putObject(request, RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            throw unavailable("저장", id, e);
        }
    }

    @Override
    public void delete(List<ProductFile> ids) {
        try {
            DeleteObjectsResponse answer =
                    s3.deleteObjects(request ->
                            request.bucket(bucket)
                                    .delete(photos ->
                                            photos.objects(
                                                    ids.stream()
                                                            .map(id ->
                                                                    ObjectIdentifier.builder()
                                                                            .key(key(id))
                                                                            .build())
                                                            .toList())));
            if (answer.hasErrors()) {
                log.warn("쓰지 않는 상품 파일이 남았다: {}", answer.errors());
            }
        } catch (SdkException e) {
            log.warn("쓰지 않는 상품 파일이 남았다: {}", ids, e);
        }
    }

    @Override
    public Optional<byte[]> find(ProductFile id) {
        GetObjectRequest request = GetObjectRequest.builder().bucket(bucket).key(key(id)).build();
        try {
            return Optional.of(s3.getObjectAsBytes(request).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            // 목록을 볼 권한을 주지 않아서, 없는 사진을 물어도 S3는 403으로 답한다.
            if (e.statusCode() != 403) {
                throw unavailable("읽기", id, e);
            }
            log.warn("상품 파일이 없거나 읽을 권한이 없다: {}", id);
            return Optional.empty();
        } catch (SdkException e) {
            throw unavailable("읽기", id, e);
        }
    }

    @Override
    public void close() {
        s3.close();
    }

    private static BusinessException unavailable(String what, ProductFile id, SdkException cause) {
        log.error("상품 파일 {} 실패: {}", what, id, cause);
        return new BusinessException(ErrorCode.IMAGE_UNAVAILABLE);
    }

    // 서버의 권한은 이 폴더에만 있다.
    private static String key(ProductFile id) {
        return "products/" + id.filename();
    }
}
