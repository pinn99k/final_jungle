package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.SearchVocabulary;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** 사진을 저장하는 곳만 바꿔 끼워, 저장하다 실패했을 때 무엇이 남는지 본다. */
@IntegrationTest
class ProductPhotosTest {

    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private ObjectMapper json;
    @Autowired private ProductStore products;
    @Autowired private SearchVocabulary vocabulary;
    @Autowired private ProductForms forms;
    @Autowired private ProductSubmissions submissions;
    @Autowired private ProductScreening screening;
    @Autowired private PlatformTransactionManager database;
    @Autowired private TransactionTemplate transaction;

    private final Photos photos = new Photos();
    private final UUID requestId = UUID.randomUUID();
    private long companyId;

    @BeforeEach
    void company() {
        companyId = fixtures.member(Role.COMPANY);
    }

    @Test
    @DisplayName("T-213-9 사진 열 장 가운데 하나를 저장하지 못하면 앞서 저장한 사진도 남지 않는다")
    void leavesNothingWhenOnePhotoFails() {
        photos.broken = 6;

        assertThatThrownBy(() -> upload(products, tenPhotos()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.IMAGE_UNAVAILABLE));

        assertThat(photos.saved).isEmpty();
        assertThat(products.findAll(companyId)).isEmpty();
    }

    @Test
    @DisplayName("T-213-9 사진 하나를 저장하지 못하면 아직 시작하지 않은 사진은 저장하지 않는다")
    void stopsAfterFailure() {
        photos.broken = 0;
        photos.together = new CountDownLatch(4);
        photos.millis = 200;

        assertThatThrownBy(() -> upload(products, tenPhotos()))
                .isInstanceOf(BusinessException.class);

        assertThat(photos.asked).hasValue(4);
        assertThat(photos.saved).isEmpty();
    }

    @Test
    @DisplayName("T-213-9 같은 요청이 한꺼번에 와도 올라간 상품의 사진만 남는다")
    void keepsOnlyPhotosOfAddedProduct() throws Exception {
        List<Callable<MyProductResponse>> taps =
                Collections.nCopies(8, () -> upload(products, tenPhotos()));
        try (ExecutorService threads = Executors.newFixedThreadPool(taps.size())) {
            for (Future<MyProductResponse> tap : threads.invokeAll(taps)) {
                tap.get();
            }
        }

        assertThat(photos.saved).containsOnlyKeys(photosOfProduct());
    }

    @Test
    @DisplayName("T-319-7 사진과 3D가 함께 저장되다가 한 파일이 실패하면 두 종류를 모두 치운다")
    void cleansModelOnFailure() {
        photos.broken = 0x46;
        List<MultipartFile> model =
                List.of(new MockMultipartFile("model", ProductModelPreviewTest.triangle()));
        assertThatThrownBy(() -> upload(products, tenPhotos(), model))
                .isInstanceOf(BusinessException.class);
        assertThat(photos.saved).isEmpty();
        assertThat(products.findAll(companyId)).isEmpty();
    }

    @Test
    @DisplayName("T-319-7 같은 등록이 겹쳐도 첫 상품에 연결된 사진과 3D만 남는다")
    void keepsOnlyWinningModel() throws Exception {
        List<MultipartFile> model =
                List.of(new MockMultipartFile("model", ProductModelPreviewTest.triangle()));
        List<Callable<MyProductResponse>> taps =
                Collections.nCopies(4, () -> upload(products, tenPhotos(), model));
        try (ExecutorService threads = Executors.newFixedThreadPool(taps.size())) {
            for (Future<MyProductResponse> tap : threads.invokeAll(taps)) tap.get();
        }
        ProductFile[] saved = photosOfProduct();
        assertThat(photos.saved)
                .hasSize(11)
                .containsKeys(saved)
                .containsKey(ProductFile.model(saved[0].id()));
    }

    @Test
    @DisplayName("T-213-9 DB에 저장하지 못하면 사진을 치운다")
    void deletesPhotosWhenProductIsNotAdded() {
        ProductStore broken =
                new ProductStore(jdbc, json) {
                    @Override
                    Optional<MyProductResponse> add(
                            long company, UUID request, ProductToAdd product, List<String> urls) {
                        throw new DataAccessResourceFailureException("넣다가 끊김");
                    }
                };

        assertThatThrownBy(() -> upload(broken, tenPhotos()))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(photos.saved).isEmpty();
    }

    @Test
    @DisplayName("T-213-9 저장하라고 한 뒤에 끊기면 상품이 아직 안 보여도 사진을 남긴다")
    void keepsPhotosWhenCommitIsUnknown() {
        List<TransactionStatus> late = new ArrayList<>();
        transaction =
                new TransactionTemplate(
                        new PlatformTransactionManager() {
                            @Override
                            public TransactionStatus getTransaction(TransactionDefinition asked) {
                                return database.getTransaction(asked);
                            }

                            @Override
                            public void commit(TransactionStatus status) {
                                late.add(status);
                                throw new TransactionSystemException("COMMIT의 답을 못 받음");
                            }

                            @Override
                            public void rollback(TransactionStatus status) {
                                database.rollback(status);
                            }
                        });

        assertThatThrownBy(() -> upload(products, tenPhotos()))
                .isInstanceOf(TransactionSystemException.class);
        database.commit(late.getFirst());

        assertThat(photos.saved).hasSize(10).containsOnlyKeys(photosOfProduct());
    }

    @Test
    @DisplayName("T-213-9 사진을 네 장씩 나란히 저장하고 순서는 올린 대로다")
    void savesFourAtOnce() {
        photos.together = new CountDownLatch(4);

        upload(products, tenPhotos());

        assertThat(photos.most).hasValue(4);
        assertThat(Stream.of(photosOfProduct()).map(id -> (int) photos.saved.get(id)[3]))
                .containsExactlyElementsOf(IntStream.range(0, 10).boxed().toList());
    }

    private MyProductResponse upload(ProductStore store, List<MultipartFile> files) {
        return upload(store, files, List.of());
    }

    private MyProductResponse upload(
            ProductStore store, List<MultipartFile> files, List<MultipartFile> models) {
        Map<String, JsonNode> details = new HashMap<>();
        Map.of(
                        "modelName", "해당 없음",
                        "certification", "해당 없음",
                        "country", "대한민국",
                        "maker", "포근공장",
                        "service", "02-000-0000")
                .forEach((key, answer) ->
                        details.put(key, JsonNodeFactory.instance.textNode(answer)));
        return new ProductService(
                        submissions, screening, json, store, photos, vocabulary, forms, transaction)
                .add(
                        companyId,
                        requestId,
                        new ProductRequest(
                                "숏 패딩",
                                90_000,
                                List.of(new ProductOption(null, null, 5)),
                                null,
                                jdbc.sql("SELECT id FROM product_kinds WHERE name='반려동물옷'")
                                        .query(Long.class)
                                        .single(),
                                null,
                                details,
                                null),
                        files,
                        models)
                .product();
    }

    /** 대표 사진부터 화면에 보이는 순서대로. */
    private ProductFile[] photosOfProduct() {
        return jdbc
                .sql(
                        """
                        SELECT unnest(image_url || extra_image_urls) FROM products
                        WHERE company_id = :company
                        """)
                .param("company", companyId)
                .query(String.class)
                .list()
                .stream()
                .map(url ->
                        ProductFile.photo(
                                UUID.fromString(
                                        url.substring(url.lastIndexOf('/') + 1).split("[?]")[0])))
                .toArray(ProductFile[]::new);
    }

    private static List<MultipartFile> tenPhotos() {
        return IntStream.range(0, 10)
                .<MultipartFile>mapToObj(i ->
                        new MockMultipartFile(
                                "images",
                                new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) i}))
                .toList();
    }

    private static class Photos implements ProductImages {

        private final Map<ProductFile, byte[]> saved = new ConcurrentHashMap<>();
        private final AtomicInteger now = new AtomicInteger();
        private final AtomicInteger most = new AtomicInteger();
        private final AtomicInteger asked = new AtomicInteger();

        /** 몇 번째 사진을 저장하지 못하나. */
        private int broken = -1;

        /** 이만큼 함께 와야 저장이 끝난다. */
        private CountDownLatch together = new CountDownLatch(0);

        /** 저장되는 사진 한 장에 걸리는 시간. */
        private int millis = 0;

        @Override
        public void save(ProductFile id, byte[] jpeg) {
            asked.incrementAndGet();
            most.accumulateAndGet(now.incrementAndGet(), Math::max);
            try {
                together.countDown();
                if (!together.await(5, TimeUnit.SECONDS) || jpeg[3] == broken) {
                    throw new BusinessException(ErrorCode.IMAGE_UNAVAILABLE);
                }
                Thread.sleep(millis);
                saved.put(id, jpeg);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            } finally {
                now.decrementAndGet();
            }
        }

        @Override
        public void delete(List<ProductFile> ids) {
            ids.forEach(saved::remove);
        }

        @Override
        public Optional<byte[]> find(ProductFile id) {
            return Optional.ofNullable(saved.get(id));
        }
    }
}
