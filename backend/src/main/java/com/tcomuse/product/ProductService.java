package com.tcomuse.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.product.ProductScreening.Verdict;
import com.tcomuse.product.ProductSubmissions.Receipt;
import com.tcomuse.search.SearchVocabulary;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** 기업이 상품을 올린다(R-801). */
@Service
class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    /** 화면이 사진을 줄여서 보내므로 넉넉하다. 더 큰 요청은 application.yml의 한도에서 먼저 막힌다. */
    static final int MAX_IMAGE_BYTES = 1024 * 1024;

    /** 대표 사진 한 장과 더 보여 줄 사진 아홉 장. 스마트스토어와 쿠팡도 같다. */
    static final int MAX_IMAGES = 10;

    /**
     * 나란히 저장하는 사진 수. 한 장을 8초까지 기다리므로({@link S3ProductImages}) 한 장씩이면 열 장이 80초까지 걸려, 화면이 기다리는 60초를
     * 넘는다. 네 장씩이면 24초 안에 끝난다. 늘리면 그만큼 메모리를 더 쓴다.
     */
    private static final int SAVES_AT_ONCE = 4;

    private final ProductStore products;
    private final ProductImages images;
    private final SearchVocabulary vocabulary;
    private final ProductForms forms;
    private final TransactionTemplate transaction;

    private final ProductSubmissions submissions;
    private final ProductScreening screening;
    private final ObjectMapper json;

    ProductService(
            ProductSubmissions submissions,
            ProductScreening screening,
            ObjectMapper json,
            ProductStore products,
            ProductImages images,
            SearchVocabulary vocabulary,
            ProductForms forms,
            TransactionTemplate transaction) {
        this.submissions = submissions;
        this.screening = screening;
        this.json = json;
        this.products = products;
        this.images = images;
        this.vocabulary = vocabulary;
        this.forms = forms;
        this.transaction = transaction;
    }

    record Upload(MyProductResponse product, Receipt receipt) {}

    /**
     * 사진을 먼저 저장한다. 거꾸로 하면 사진 없는 상품이 생길 수 있다. 상품을 저장하지 못하면 사진을 치운다. S3를 기다리는 동안 DB 커넥션을 잡지 않게 트랜잭션은
     * 저장할 때만 연다.
     *
     * @param requestId 화면이 만든 번호. 답을 못 받아 같은 번호로 다시 보내면 새로 만들지 않고 처음의 답을 준다
     * @param photos 첫 장이 목록에 보이는 대표 사진이다
     */
    Upload add(long companyId, UUID requestId, ProductRequest written, List<MultipartFile> photos) {
        return add(companyId, requestId, written, photos, List.of());
    }

    Upload add(
            long companyId,
            UUID requestId,
            ProductRequest written,
            List<MultipartFile> photos,
            List<MultipartFile> models) {
        requirePhotos(photos);
        vocabulary.requireKind(written.kindId());
        ProductForm form = forms.of(written.kindId());
        byte[] model = readModel(photos, models);
        ProductToAdd product = check(written, photos, form, model);
        var appeal = written.appeal();
        String fingerprint = fingerprint(product, appeal);
        var earlier = previous(companyId, requestId, product, fingerprint);
        if (earlier.isPresent()) return earlier.get();

        ProductPolicy.validate(product, form);
        if (appeal != null) {
            if (appeal.explanation().indexOf(0) >= 0)
                throw new BusinessException(ErrorCode.VALIDATION_ERROR);
            submissions.requireRejected(companyId, appeal.originalId());
        }
        Verdict verdict =
                appeal != null
                        ? Verdict.UNCERTAIN
                        : screening.evaluate(
                                product,
                                submissions.kind(product.kindId()),
                                photos,
                                form.automaticApproval());
        List<ProductFile> saved = saveAll(photos, model);
        Optional<Upload> added =
                addOrDelete(companyId, requestId, product, saved, fingerprint, verdict, appeal);
        if (added.isEmpty()) {
            images.delete(saved);
            return previous(companyId, requestId, product, fingerprint)
                    .orElseThrow(() ->
                            new BusinessException(ErrorCode.INVALID_STATE, "이미 이의제기를 접수한 신청입니다."));
        }
        if (added.get().product() != null) learn(product.tags());
        return added.get();
    }

    private String fingerprint(ProductToAdd product, ProductRequest.Appeal appeal) {
        try {
            byte[] serialized =
                    json.writer()
                            .with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                            .writeValueAsBytes(appeal == null ? product : List.of(product, appeal));
            return HexFormat.of().formatHex(sha256().digest(serialized));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Optional<Upload> previous(
            long companyId, UUID requestId, ProductToAdd product, String fingerprint) {
        var receipt = submissions.find(companyId, requestId, fingerprint);
        if (receipt.isPresent() && !receipt.get().status().equals("APPROVED"))
            return Optional.of(new Upload(null, receipt.get()));
        // 검수 도입 전에 올린 상품도 기존 재전송 규칙을 지킨다.
        return products.findAdded(companyId, requestId, product)
                .map(earlier -> {
                    if (!earlier.same())
                        throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
                    return new Upload(earlier.product(), null);
                });
    }

    void decide(long id, long reviewer, boolean approve, String reason) {
        var pending =
                transaction.execute(status -> {
                    var row = submissions.lock(id);
                    if ((!approve || row.appeal())
                            && (reason == null || reason.isBlank() || reason.indexOf(0) >= 0))
                        throw new BusinessException(
                                ErrorCode.VALIDATION_ERROR,
                                row.appeal() ? "재심사 사유를 적어 주세요." : "반려 사유를 적어 주세요.");
                    if (approve)
                        publish(
                                row.id(),
                                row.companyId(),
                                row.requestId(),
                                row.product(),
                                row.photos(),
                                reviewer,
                                row.appeal() ? reason.strip() : null);
                    else submissions.finish(id, reviewer, null, reason.strip());
                    return row;
                });
        if (approve) learn(pending.product().tags());
        else images.delete(files(pending.photos(), pending.product().hasModel()));
    }

    private MyProductResponse publish(
            long id,
            long company,
            UUID requestId,
            ProductToAdd product,
            List<UUID> photos,
            Long reviewer,
            String reason) {
        List<String> urls =
                photos.stream()
                        .map(photo ->
                                ProductFile.photo(photo)
                                        .photoUrl(
                                                product.hasModel()
                                                        && photo.equals(photos.getFirst())))
                        .toList();
        var added = products.add(company, requestId, product, urls).orElseThrow();
        submissions.finish(id, reviewer, added.id(), reason);
        return added;
    }

    boolean published(UUID photo) {
        return submissions.published(photo);
    }

    List<ProductFile> saveEvidence(List<MultipartFile> photos) {
        if (photos.isEmpty()) return List.of();
        if (photos.size() > 3)
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "증빙 사진은 3장까지 올릴 수 있습니다.");
        requirePhotos(photos);
        return saveAll(photos, null);
    }

    void attachModel(long id, long companyId, List<MultipartFile> models) {
        if (models.size() != 1 || models.getFirst().getSize() > ProductGlb.MAX_BYTES) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "1 MiB 이하의 3D 파일 하나를 올려 주세요.");
        }
        byte[] bytes = read(models.getFirst());
        if (!ProductGlb.valid(bytes)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "방송용 3D 파일을 확인해 주세요.");
        }
        // 대표 사진 번호로 파일 이름이 정해진다. 먼저 연결된 파일을 덮어쓰지 않도록 저장까지 상품 행을 잠근다.
        transaction.executeWithoutResult(status -> {
            var target =
                    products.lockModelTarget(id, companyId)
                            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
            ProductFile photo;
            try {
                photo = ProductFile.registeredPhoto(target.photo());
            } catch (IllegalArgumentException e) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "등록된 상품 사진을 확인해 주세요.");
            }
            var model = ProductFile.model(photo.id());
            if (ProductFile.modelUrl(target.photo()) != null) {
                if (images.find(model).filter(saved -> Arrays.equals(saved, bytes)).isPresent())
                    return;
                throw new BusinessException(ErrorCode.INVALID_STATE, "이미 3D가 연결된 상품이에요.");
            }
            if (target.extraPhotos() < 2) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "사진이 세 장 이상인 상품을 골라 주세요.");
            }
            images.save(model, bytes);
            products.markModel(id, photo);
        });
    }

    byte[] model(UUID id, Long broadcastId, Long memberId) {
        if (!products.canReadModel(ProductFile.photo(id).photoUrl(true), broadcastId, memberId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "3D 파일을 찾을 수 없습니다.");
        }
        return images.find(ProductFile.model(id))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "3D 파일을 찾을 수 없습니다."));
    }

    private static byte[] readModel(List<MultipartFile> photos, List<MultipartFile> models) {
        if (models.isEmpty()) {
            return null;
        }
        if (models.size() != 1 || models.getFirst().getSize() > ProductGlb.MAX_DRACO_BYTES) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "8 MiB 이하의 3D 파일 하나를 올려 주세요.");
        }
        byte[] data = read(models.getFirst());
        if (!ProductGlb.validUpload(data, photos.size())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "3D 파일을 확인해 주세요.");
        }
        return data;
    }

    private static List<ProductFile> files(List<UUID> photos, boolean hasModel) {
        List<ProductFile> files = new ArrayList<>();
        photos.forEach(id -> files.add(ProductFile.photo(id)));
        if (hasModel) files.add(ProductFile.model(photos.getFirst()));
        return files;
    }

    private List<ProductFile> saveAll(List<MultipartFile> photos, byte[] model) {
        List<ProductFile> ids =
                files(photos.stream().map(photo -> UUID.randomUUID()).toList(), model != null);
        AtomicBoolean failed = new AtomicBoolean();
        try (ExecutorService workers = Executors.newFixedThreadPool(SAVES_AT_ONCE)) {
            CompletableFuture<?>[] saves =
                    IntStream.range(0, ids.size())
                            .mapToObj(i ->
                                    CompletableFuture.runAsync(
                                            () -> saveUnless(failed, ids.get(i), photos, i, model),
                                            workers))
                            .toArray(CompletableFuture[]::new);
            // 하나가 실패해도 이미 저장하고 있는 것은 끝나기를 기다린다. 먼저 치우면 그 뒤에 저장된 사진이 남는다.
            CompletableFuture.allOf(saves).join();
        } catch (CompletionException e) {
            images.delete(ids);
            throw e.getCause() instanceof RuntimeException cause ? cause : e;
        }
        return ids;
    }

    /** 앞의 사진이 실패했으면 저장하지 않는다. S3가 멈췄을 때 남은 사진까지 기다리면 기업이 실패를 24초 뒤에 안다. */
    private void saveUnless(
            AtomicBoolean failed,
            ProductFile id,
            List<MultipartFile> photos,
            int index,
            byte[] model) {
        if (failed.get()) {
            return;
        }
        try {
            images.save(id, id.model() ? model : read(photos.get(index)));
        } catch (RuntimeException e) {
            failed.set(true);
            throw e;
        }
    }

    /**
     * 저장하지 못하면 사진을 치운다. COMMIT을 보낸 뒤에 실패했으면 저장됐을 수도 있어 사진을 남긴다. 그때 상품이 있는지 다시 묻는 것으로는 모자란다. COMMIT이
     * 아직 끝나지 않았으면 없다고 나오고, 그 뒤에 저장되면 사진 없는 상품이 보인다.
     */
    private Optional<Upload> addOrDelete(
            long companyId,
            UUID requestId,
            ProductToAdd product,
            List<ProductFile> saved,
            String fingerprint,
            Verdict verdict,
            ProductRequest.Appeal appeal) {
        List<UUID> photos =
                saved.stream().filter(file -> !file.model()).map(ProductFile::id).toList();
        AtomicBoolean committing = new AtomicBoolean();
        try {
            return transaction.execute(status -> {
                var added =
                        submissions
                                .submit(
                                        companyId,
                                        requestId,
                                        product,
                                        photos,
                                        fingerprint,
                                        verdict,
                                        appeal)
                                .map(receipt ->
                                        verdict == Verdict.MATCH
                                                ? new Upload(
                                                        publish(
                                                                receipt.submissionId(),
                                                                companyId,
                                                                requestId,
                                                                product,
                                                                photos,
                                                                null,
                                                                null),
                                                        null)
                                                : new Upload(null, receipt));
                committing.set(true);
                return added;
            });
        } catch (RuntimeException e) {
            if (committing.get()) {
                log.warn("상품이 저장됐는지 몰라 사진을 남긴다: {}", saved, e);
            } else {
                images.delete(saved);
            }
            throw e;
        }
    }

    private ProductToAdd check(
            ProductRequest written, List<MultipartFile> photos, ProductForm form, byte[] model) {
        if ((written.name() + written.description()).indexOf('\0') >= 0) {
            // PostgreSQL의 글자에는 NUL을 담지 못한다.
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이름이나 설명에 저장할 수 없는 글자가 있습니다.");
        }
        form.requireOptions(written.options());
        ProductDetails details = ProductDetails.of(form.tidy(written.details()));
        List<String> colors =
                vocabulary.colorsIn(
                        written.options().stream()
                                .map(ProductOption::color)
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList());
        return ProductToAdd.of(
                written,
                details,
                colors,
                vocabulary.tidyTags(written.tags()),
                hashOf(photos, model),
                model != null);
    }

    static void requirePhotos(List<MultipartFile> photos) {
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

    private static String hashOf(List<MultipartFile> photos, byte[] model) {
        MessageDigest all = sha256();
        photos.forEach(photo -> all.update(sha256().digest(read(photo))));
        if (model != null) {
            // 사진만 올린 예전 요청의 값은 유지하고, 사진을 한 장 더 올린 경우와 구분한다.
            all.update((byte) 1);
            all.update(sha256().digest(model));
        }
        return HexFormat.of().formatHex(all.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 쓸 때마다 읽는다. 열 장을 한꺼번에 들고 있으면 여럿이 함께 올릴 때 메모리가 모자란다. */
    static byte[] read(MultipartFile photo) {
        try {
            return photo.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
