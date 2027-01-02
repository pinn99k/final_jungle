package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class ProductUploadTest {

    private static final byte[] PHOTO = photo(5_000);

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private Flyway flyway;

    private long companyId;
    private Browser company;

    @BeforeEach
    void company() {
        companyId = fixtures.member(Role.COMPANY);
        company = Browser.as(port, companyId);
    }

    @Test
    @DisplayName("T-37 상품을 올리면 내 상품에 나오고 사진은 누구나 본다")
    void uploads() throws Exception {
        Answer answer = upload(company, product(), PHOTO);

        assertThat(answer.status()).isEqualTo(201);
        assertThat(company.get("/api/products/mine").data()).containsExactly(answer.data());
        assertThat(answer.data().path("name").asText()).isEqualTo("숏 패딩");
        assertThat(answer.data().path("price").asInt()).isEqualTo(90_000);
        assertThat(answer.data().path("stock").asInt()).isEqualTo(5);
        Map<String, Object> saved =
                jdbc.sql(
                                """
                                SELECT p.material, p.care, p.size_guide, o.color, o.size, o.stock
                                FROM products p JOIN product_options o ON o.product_id = p.id
                                WHERE p.company_id = :company
                                """)
                        .param("company", companyId)
                        .query()
                        .singleRow();
        assertThat(saved)
                .containsEntry("material", "오리털")
                .containsEntry("care", null)
                .containsEntry("size_guide", null)
                .containsEntry("color", null)
                .containsEntry("size", null)
                .containsEntry("stock", 5);

        HttpResponse<byte[]> photo = image(answer.data().path("imageUrl").asText());
        assertThat(photo.statusCode()).isEqualTo(200);
        assertThat(photo.body()).isEqualTo(PHOTO);
        assertThat(photo.headers().firstValue("Content-Type")).contains("image/jpeg");
        assertThat(photo.headers().firstValue("Cache-Control").orElse(""))
                .contains("max-age=0", "must-revalidate", "private");
        assertThat(image("/api/products/images/" + UUID.randomUUID()).statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-319-6 검수한 3D는 대표 사진과 함께 등록되고 AI 방송에서 읽는다")
    void modelUpload() throws Exception {
        UUID key = UUID.randomUUID();
        List<byte[]> photos = List.of(PHOTO, photo(10), photo(11));
        byte[] model = ProductModelPreviewTest.triangle();
        Answer created = uploadModel(key, photos, model);
        assertThat(created.status()).isEqualTo(201);
        String url = created.data().path("imageUrl").asText();
        assertThat(url).endsWith("?model=1");
        long productId = created.data().path("id").asLong();
        Answer booked =
                company.post(
                        "/api/broadcasts",
                        Map.of(
                                "title",
                                "상품 3D 보기",
                                "aiHosted",
                                true,
                                "hostId",
                                companyId,
                                "productIds",
                                List.of(productId)));
        assertThat(booked.status()).isEqualTo(201);
        String broadcast = "/api/broadcasts/" + booked.data().path("id").asLong();
        assertThat(company.post(broadcast + "/start").status()).isEqualTo(200);
        assertThat(
                        company.post(broadcast + "/current-product", Map.of("productId", productId))
                                .status())
                .isEqualTo(200);
        Browser viewer = Browser.visit(port);
        JsonNode live = viewer.get(broadcast).data();
        long current = live.at("/current/productId").asLong();
        assertThat(current).isEqualTo(productId);
        assertThat(live.at("/products/0/id").asLong()).isEqualTo(current);
        assertThat(live.at("/products/0/imageUrl").asText()).isEqualTo(url);
        JsonNode details = viewer.get("/api/products/" + current).data();
        assertThat(details.path("extraImageUrls").size()).isEqualTo(2);
        assertThat(details.path("extraImageUrls").get(0).asText()).doesNotContain("?");
        assertThat(live.path("aiHosted").asBoolean()).isTrue();
        assertThat(details.has("modelUrl")).isFalse();
        String modelUrl = created.data().path("modelUrl").asText();
        assertThat(modelUrl).isEqualTo(url.replace("?model=1", "?format=glb"));
        assertThat(image(url).body()).isEqualTo(PHOTO);
        assertThat(company.get(modelUrl).status()).isEqualTo(200);
        assertThat(image(modelUrl).statusCode()).isEqualTo(404);
        String liveUrl = modelUrl + "&broadcastId=" + booked.data().path("id").asLong();
        HttpResponse<byte[]> glb = image(liveUrl);
        assertThat(glb.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(glb.statusCode()).isEqualTo(200);
        assertThat(glb.headers().firstValue("Content-Type")).contains("model/gltf-binary");
        assertThat(glb.body()).isEqualTo(model);
        // T-319-32 이미 받은 방송 주소로도 판매 중지된 모델을 다시 받을 수 없다.
        var admin = Browser.as(port, fixtures.member(Role.ADMIN));
        String review = "/api/admin/products/" + productId;
        String actions = review + "/actions";
        assertThat(
                        admin.post(
                                        actions,
                                        Map.of(
                                                "decision",
                                                "HOLD",
                                                "category",
                                                "IMAGE_MISMATCH",
                                                "lastActionId",
                                                0,
                                                "reason",
                                                "구성 확인"))
                                .status())
                .isEqualTo(200);
        assertThat(image(url).statusCode()).isEqualTo(404);
        assertThat(image(liveUrl).statusCode()).isEqualTo(404);
        assertThat(company.get(modelUrl).status()).isEqualTo(404);
        assertThat(admin.get(review + "/images/0").status()).isEqualTo(200);
        long last = admin.get(actions).data().at("/items/0/id").asLong();
        assertThat(
                        admin.post(
                                        actions,
                                        Map.of(
                                                "decision",
                                                "RESTORE",
                                                "lastActionId",
                                                last,
                                                "reason",
                                                "구성 확인 완료"))
                                .status())
                .isEqualTo(200);
        assertThat(image(url).body()).isEqualTo(PHOTO);
        assertThat(image(liveUrl).body()).isEqualTo(model);

        // 소명용 증빙은 대표 사진·모델과 별개다. 재심사가 끝났을 때 증빙만 사라져야 한다.
        long restored = admin.get(actions).data().at("/items/0/id").asLong();
        assertThat(
                        admin.post(
                                        actions,
                                        Map.of(
                                                "decision",
                                                "HOLD",
                                                "category",
                                                "IMAGE_MISMATCH",
                                                "lastActionId",
                                                restored,
                                                "reason",
                                                "사진 대조"))
                                .status())
                .isEqualTo(200);
        long held = admin.get(actions).data().at("/items/0/id").asLong();
        var appeal =
                company.postWithFiles(
                        UUID.randomUUID(),
                        "/api/products/mine/holds/" + held + "/appeal",
                        "appeal",
                        Map.of("explanation", "상품 구성을 확인해 주세요."),
                        "images",
                        List.of(photo(12)));
        assertThat(appeal.status()).isEqualTo(202);
        String evidence = "/api/admin/product-holds/" + held + "/images/0";
        assertThat(admin.get(evidence).status()).isEqualTo(200);
        assertThat(image(liveUrl).statusCode()).isEqualTo(404);
        assertThat(company.get(modelUrl).status()).isEqualTo(404);
        assertThat(
                        admin.post(
                                        actions,
                                        Map.of(
                                                "decision",
                                                "LIFT",
                                                "lastActionId",
                                                held,
                                                "reason",
                                                "증빙 대조 완료"))
                                .status())
                .isEqualTo(200);
        assertThat(admin.get(evidence).status()).isEqualTo(404);
        assertThat(image(url).body()).isEqualTo(PHOTO);
        assertThat(image(liveUrl).body()).isEqualTo(model);
        assertThat(company.post(broadcast + "/end").status()).isEqualTo(200);
        assertThat(image(liveUrl).statusCode()).isEqualTo(404);
        assertThat(uploadModel(key, photos, model).data()).isEqualTo(created.data());
        byte[] changed = model.clone();
        changed[changed.length - 20] = 0;
        assertThat(uploadModel(key, photos, changed).status()).isEqualTo(409);
        assertThat(upload(company, key, product(), photos).status()).isEqualTo(409);
        assertThat(company.get("/api/products/mine").data()).hasSize(1);
    }

    @Test
    @DisplayName("T-319-6 파일이 잘못되면 등록하지 않고 사진만으로 다시 등록할 수 있다")
    void invalidModel() throws Exception {
        UUID key = UUID.randomUUID();
        List<byte[]> photos = List.of(PHOTO, photo(10), photo(11));
        assertThat(
                        uploadModel(key, photos.subList(0, 2), ProductModelPreviewTest.triangle())
                                .status())
                .isEqualTo(400);
        assertThat(uploadModel(key, photos, new byte[1024 * 1024 + 1]).status()).isEqualTo(400);
        assertThat(uploadModel(key, photos, new byte[] {1, 2}).status()).isEqualTo(400);
        assertThat(uploadModel(key, photos, new byte[0]).status()).isEqualTo(400);
        Answer created = upload(company, key, product(), photos);
        assertThat(created.status()).isEqualTo(201);
        assertThat(uploadModel(key, photos, ProductModelPreviewTest.triangle()).status())
                .isEqualTo(409);
        String url = created.data().path("imageUrl").asText();
        assertThat(url).doesNotContain("?");
        assertThat(image(url + "?format=glb").statusCode()).isEqualTo(404);
        JsonNode detail = company.get("/api/products/" + created.data().path("id").asLong()).data();
        assertThat(detail.has("modelUrl")).isFalse();
    }

    @Test
    @DisplayName("T-319-12 일반 방송, 대기·종료, 다른 상품, 다른 기업에는 압축본을 제공하지 않는다")
    void onlyLiveAi() throws Exception {
        byte[] model = ProductDracoTest.sample();
        Answer created = uploadModel(UUID.randomUUID(), List.of(PHOTO), model);
        assertThat(created.status()).isEqualTo(201);
        long productId = created.data().path("id").asLong();
        String url = created.data().path("modelUrl").asText();
        assertThat(company.get("/api/products/mine").data().get(0).path("modelUrl").asText())
                .isEqualTo(url);
        assertThat(company.get(url).status()).isEqualTo(200);
        assertThat(Browser.as(port, fixtures.member(Role.COMPANY)).get(url).status())
                .isEqualTo(404);
        assertThat(image(url).statusCode()).isEqualTo(404);
        Answer other = uploadModel(UUID.randomUUID(), List.of(PHOTO), model);
        String otherUrl = other.data().path("modelUrl").asText();
        for (boolean ai : List.of(false, true)) {
            Map<String, Object> request =
                    new HashMap<>(
                            Map.of(
                                    "title",
                                    "AI 쇼호스트",
                                    "hostId",
                                    companyId,
                                    "productIds",
                                    List.of(productId)));
            if (ai) request.put("aiHosted", true);
            Answer booked = company.post("/api/broadcasts", request);
            assertThat(booked.status()).isEqualTo(201);
            long id = booked.data().path("id").asLong();
            String broadcast = "/api/broadcasts/" + id;
            String suffix = "&broadcastId=" + id;
            assertThat(image(url + suffix).statusCode()).isEqualTo(404);
            assertThat(company.post(broadcast + "/start").status()).isEqualTo(200);
            JsonNode live = Browser.visit(port).get(broadcast).data();
            assertThat(live.get("aiHosted").asBoolean()).isEqualTo(ai);
            assertThat(image(otherUrl + suffix).statusCode()).isEqualTo(404);
            var response = image(url + suffix);
            assertThat(response.statusCode()).isEqualTo(ai ? 200 : 404);
            if (ai) assertThat(response.body()).isEqualTo(model);
            assertThat(company.post(broadcast + "/end").status()).isEqualTo(200);
            assertThat(image(url + suffix).statusCode()).isEqualTo(404);
        }
    }

    @Test
    @DisplayName("T-319-12 다른 쇼호스트에게 맡기는 방송은 AI로 예약할 수 없다")
    void requireOwnAiHost() {
        var data =
                Map.of(
                        "title",
                        "방송",
                        "aiHosted",
                        true,
                        "hostId",
                        fixtures.member(Role.SHOWHOST),
                        "productIds",
                        List.of());
        assertThat(company.post("/api/broadcasts", data).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-318-12 본인 공개 상품에만 생성한 3D를 연결하고 생방송에서 같은 파일을 읽는다")
    void attachModel() throws Exception {
        byte[] model = ProductModelPreviewTest.triangle();
        var added = upload(company, product(), List.of(PHOTO, photo(10), photo(11)));
        long id = added.data().path("id").asLong();
        String path = "/api/products/" + id + "/model";
        String url = added.data().path("imageUrl").asText() + "?format=glb";
        assertThat(Browser.visit(port).putModel(path, model).status()).isEqualTo(401);
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            assertThat(Browser.as(port, fixtures.member(role)).putModel(path, model).status())
                    .isEqualTo(403);
        }
        assertThat(Browser.as(port, fixtures.member(Role.COMPANY)).putModel(path, model).status())
                .isEqualTo(404);
        assertThat(company.putModel(path, PHOTO).status()).isEqualTo(400);
        assertThat(company.putModel(path, new byte[ProductGlb.MAX_BYTES + 1]).status())
                .isEqualTo(400);
        jdbc.sql("UPDATE products SET review_held=true WHERE id=:id").param("id", id).update();
        assertThat(company.putModel(path, model).status()).isEqualTo(404);
        jdbc.sql("UPDATE products SET review_held=false WHERE id=:id").param("id", id).update();
        assertThat(company.get(url).status()).isEqualTo(404);
        assertThat(company.putModel(path, model).status()).isEqualTo(200);
        assertThat(company.putModel(path, model).status()).isEqualTo(200);
        assertThat(company.get("/api/products/mine").data().get(0).path("modelUrl").asText())
                .isEqualTo(url);
        assertThat(company.get(url).status()).isEqualTo(200);
        assertThat(image(url).statusCode()).isEqualTo(404);
        Answer booked =
                company.post(
                        "/api/broadcasts",
                        Map.of(
                                "title",
                                "윤곽 확인",
                                "hostId",
                                companyId,
                                "aiHosted",
                                true,
                                "productIds",
                                List.of(id)));
        long broadcastId = booked.data().path("id").asLong();
        String liveUrl = url + "&broadcastId=" + broadcastId;
        String broadcast = "/api/broadcasts/" + broadcastId;
        assertThat(image(liveUrl).statusCode()).isEqualTo(404);
        assertThat(company.post(broadcast + "/start").status()).isEqualTo(200);
        assertThat(image(liveUrl).body()).isEqualTo(model);
        assertThat(company.post(broadcast + "/end").status()).isEqualTo(200);
        assertThat(image(liveUrl).statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-318-12 두 창이 동시에 다른 모델을 연결해도 하나만 성공하고 먼저 저장한 파일만 재사용한다")
    void attachModelOnce() throws Exception {
        byte[] first = ProductModelPreviewTest.triangle();
        byte[] second = first.clone();
        second[second.length - 20] = 0;
        var added = upload(company, product(), List.of(PHOTO, photo(10), photo(11)));
        String path = "/api/products/" + added.data().path("id").asLong() + "/model";
        Browser other = Browser.as(port, companyId);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> company.putModel(path, first).status());
            var two = pool.submit(() -> other.putModel(path, second).status());
            assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(200, 409);
            assertThat(company.putModel(path, first).status()).isEqualTo(one.get());
            assertThat(company.putModel(path, second).status()).isEqualTo(two.get());
        }
    }

    private Answer uploadModel(UUID key, List<byte[]> photos, byte[] model) {
        return company.postWithFiles(
                key, "/api/products", "product", product(), "images", photos, model);
    }

    @Test
    @DisplayName("T-318-2 기업만 진행자 목소리를 요청하고 잘못된 한 줄은 AI 호출 전에 거절한다")
    void presenterOnlyCompany() {
        String path = "/api/products/presenter-voice";
        Map<String, String> line = Map.of("text", "안녕하세요");
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            assertThat(Browser.as(port, fixtures.member(role)).post(path, line).status())
                    .as("%s", role)
                    .isEqualTo(403);
        }
        assertThat(Browser.visit(port).post(path, line).status()).isEqualTo(401);
        for (Object invalid :
                List.of(" ", "가".repeat(81), "첫 줄\n둘째 줄", "첫 줄\r둘째 줄", "공백\t제어", 123, true)) {
            Answer answer = company.post(path, Map.of("text", invalid));
            assertThat(answer.status()).isEqualTo(400);
            assertThat(answer.errorCode()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(company.post(path, Map.of()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("T-319-8 기업만 미리보기를 요청하고 사진 수가 잘못되면 AI 호출 전에 거절한다")
    void previewOnlyCompany() {
        assertThat(preview(company).status()).isEqualTo(400);
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            assertThat(preview(Browser.as(port, fixtures.member(role))).status())
                    .as("%s", role)
                    .isEqualTo(403);
        }
        assertThat(preview(Browser.visit(port)).status()).isEqualTo(401);
    }

    private Answer preview(Browser browser) {
        return browser.postWithFiles(
                UUID.randomUUID(),
                "/api/products/model-preview",
                null,
                null,
                "images",
                List.of(PHOTO));
    }

    @Test
    @DisplayName("T-38 이름, 사진, 가격, 재고가 없거나 잘못되면 올라가지 않는다")
    void rejectsWrongValues() {
        for (String missing : List.of("name", "price", "options")) {
            Map<String, Object> product = product();
            product.remove(missing);
            assertRejected(upload(company, product, PHOTO), missing + " 없음");
        }
        Map<String, Object> wrong =
                Map.of(
                        "name",
                        " ",
                        "price",
                        0,
                        "options",
                        List.of(),
                        "description",
                        "가".repeat(5001));
        wrong.forEach((name, value) -> {
            Map<String, Object> product = product();
            product.put(name, value);
            assertRejected(upload(company, product, PHOTO), name);
        });
        assertRejected(upload(company, with(product(), "price", 99), PHOTO), "T-336-32 99원");
        assertRejected(upload(company, product(), List.of()), "사진 없음");
        assertRejected(upload(company, product(), Collections.nCopies(11, PHOTO)), "사진 열한 장");
        assertRejected(upload(company, product(), new byte[0]), "빈 사진");
        assertRejected(
                upload(company, product(), "<svg onload=x>".getBytes(StandardCharsets.UTF_8)),
                "사진이 아닌 파일");
        assertRejected(upload(company, product(), photo(1024 * 1024 + 1)), "1MB가 넘는 사진");
        assertRejected(
                upload(company, with(product(), "description", "가\0나"), PHOTO), "저장할 수 없는 글자");
        assertRejected(
                upload(
                        company,
                        product(),
                        List.of(PHOTO, "<svg>".getBytes(StandardCharsets.UTF_8))),
                "뒤의 사진만 JPEG가 아님");
        assertThat(company.get("/api/products/mine").data()).isEmpty();
    }

    @Test
    @DisplayName("T-38 기업만 상품을 올린다")
    void onlyCompany() {
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(upload(other, product(), PHOTO).status()).as("%s", role).isEqualTo(403);
            assertThat(other.get("/api/products/form").status()).as("%s", role).isEqualTo(403);
        }
        assertThat(upload(Browser.visit(port), product(), PHOTO).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-72 종류와 색은 목록에서 고르고, 같은 뜻의 태그는 한 가지로 저장한다")
    void savesSearchFields() {
        JsonNode choices = company.get("/api/products/choices").data();
        long padding = kind("패딩");
        assertThat(choices.path("colors").toString()).contains("검은색").doesNotContain("블랙");
        assertThat(kindsCalled(choices, "딸기")).containsExactly("과일");
        assertThat(kindsCalled(choices, "외투")).contains("패딩", "코트").doesNotContain("소파");

        Map<String, Object> product = product();
        product.put("kindId", padding);
        product.put("details", padding());
        product.put("options", List.of(option("블랙", null, 5)));
        product.put("tags", List.of("오피스 룩", "출근용", "Goose Down", " "));
        assertThat(upload(company, product, PHOTO).status()).isEqualTo(201);

        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT kind_id || '|' || array_to_string(colors, ',') || '|' || array_to_string(tags, ',')
                                        FROM products WHERE company_id = :company
                                        """)
                                .param("company", companyId)
                                .query(String.class)
                                .single())
                .isEqualTo(padding + "|검은색|오피스룩,출근용,goosedown");

        Map.of(
                        "kindId", 999_999,
                        "details", with(details(), "color", "검은색"),
                        "tags", Collections.nCopies(11, "태그"))
                .forEach((name, value) -> {
                    Map<String, Object> wrong = product();
                    wrong.put(name, value);
                    assertRejected(upload(company, wrong, PHOTO), name);
                });
        Map<String, Object> longTag = product();
        longTag.put("tags", List.of("가".repeat(21)));
        assertRejected(upload(company, longTag, PHOTO), "긴 태그");
    }

    @Test
    @DisplayName("T-72 처음 보는 태그는 기업 세 곳이 써야 사전에 오른다")
    void learnsTagFromThreeCompanies() {
        Map<String, Object> product = product();
        product.put("tags", List.of("꿀잠템"));

        upload(company, product, PHOTO);
        upload(company, product, PHOTO);
        upload(company, product, PHOTO);
        upload(Browser.as(port, fixtures.member(Role.COMPANY)), product, PHOTO);
        assertThat(inDictionary("꿀잠템")).isFalse();

        upload(Browser.as(port, fixtures.member(Role.COMPANY)), product, PHOTO);
        assertThat(inDictionary("꿀잠템")).isTrue();
    }

    @Test
    @DisplayName("T-72 태그를 사전에 올리지 못해도 상품은 올라간다")
    void uploadsEvenIfTagIsNotLearned() {
        Map<String, Object> product = product();
        product.put("tags", List.of("못배울말"));
        upload(Browser.as(port, fixtures.member(Role.COMPANY)), product, PHOTO);
        upload(Browser.as(port, fixtures.member(Role.COMPANY)), product, PHOTO);

        jdbc.sql("ALTER TABLE search_words ADD CONSTRAINT refuse CHECK (word <> '못배울말')").update();
        try {
            assertThat(upload(company, product, PHOTO).status()).isEqualTo(201);
        } finally {
            jdbc.sql("ALTER TABLE search_words DROP CONSTRAINT refuse").update();
        }
        assertThat(inDictionary("못배울말")).isFalse();
        assertThat(company.get("/api/products/mine").data()).hasSize(1);
    }

    @Test
    @DisplayName("T-72 고를 목록은 기업만 본다")
    void onlyCompanyReadsChoices() {
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.get("/api/products/choices").status()).as("%s", role).isEqualTo(403);
        }
        assertThat(Browser.visit(port).get("/api/products/choices").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-213-1 고른 종류마다 묻는 것이 다르고, 목록에 없으면 어느 상품에나 묻는 것이 온다")
    void asksByKind() {
        assertThat(asked(kind("패딩"))).contains("filling", "madeOn").doesNotContain("origin");
        assertThat(asked(kind("과일"))).contains("origin", "weight").doesNotContain("color");
        assertThat(
                        company.get("/api/products/form?kindId=" + kind("립스틱"))
                                .data()
                                .path("color")
                                .path("required")
                                .asText())
                .isEqualTo("false");
        assertThat(asked(null)).contains("certification").doesNotContain("filling");
        assertThat(Browser.visit(port).get("/api/products/form").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-213-2 종류마다 적은 것, 설명, 사진 여러 장을 적은 그대로 저장한다")
    void savesDetails() {
        Map<String, Object> details = padding();
        details.put("weight", Map.of("value", 0.72, "unit", "kg"));
        details.put("thickness", "얇아요");
        details.put("length", " ");
        Map<String, Object> product = product();
        product.put("kindId", kind("패딩"));
        product.put("details", details);
        product.put("options", List.of(option("검은색", null, 1)));
        product.put("description", " 등판이 얇아요.\n코트 안에도 입어요. ");

        Answer answer =
                upload(
                        company,
                        product,
                        IntStream.range(0, 10).mapToObj(i -> photo(10 + i)).toList());

        assertThat(answer.status()).isEqualTo(201);
        Map<String, Object> saved =
                jdbc.sql(
                                """
                                SELECT material, care, size_guide, description,
                                       image_url = :first AS first_photo,
                                       cardinality(extra_image_urls) AS extra_photos,
                                       details ->> 'thickness' AS thickness,
                                       details -> 'weight' = '{"value": 0.72, "unit": "kg", "g": 720}'
                                           AS weight,
                                       details ->> 'functionProof' AS none,
                                       details ?? 'length' AS blank,
                                       details ?? 'material' AS twice
                                FROM products WHERE company_id = :company
                                """)
                        .param("first", answer.data().path("imageUrl").asText())
                        .param("company", companyId)
                        .query()
                        .singleRow();
        assertThat(saved)
                .containsEntry("material", "겉감 나일론 100%")
                .containsEntry("care", "찬물에 손세탁")
                .containsEntry("size_guide", "M 가슴둘레 101cm")
                .containsEntry("description", "등판이 얇아요.\n코트 안에도 입어요.")
                .containsEntry("first_photo", true)
                .containsEntry("extra_photos", 9)
                .containsEntry("thickness", "얇아요")
                .containsEntry("weight", true)
                .containsEntry("none", "해당 없음")
                .containsEntry("blank", false)
                .containsEntry("twice", false);
    }

    @Test
    @DisplayName("T-213-8 올린 사진, 설명, 정보가 묻던 순서대로 상품 화면에 보인다")
    void showsWhatWasWritten() {
        Map<String, Object> details = padding();
        details.put("weight", Map.of("value", 1200, "unit", "g"));
        details.put("fit", "오버핏");
        Map<String, Object> product = product();
        product.put("kindId", kind("패딩"));
        product.put("details", details);
        product.put(
                "options",
                List.of(option("차콜", "M", 3), option("크림", "M", 0), option("차콜", "L", 1)));
        product.put("description", "등판이 얇아요.\n코트 안에도 입어요.");
        Answer added = upload(company, product, List.of(photo(10), photo(20), photo(30)));

        JsonNode shown = detail(added);

        assertThat(shown.path("imageUrl")).isEqualTo(added.data().path("imageUrl"));
        assertThat(shown.path("extraImageUrls"))
                .hasSize(2)
                .extracting(url -> image(url.asText()).body().length)
                .containsExactly(20, 30);
        assertThat(shown.path("description").asText()).isEqualTo("등판이 얇아요.\n코트 안에도 입어요.");
        assertThat(shown.path("origin").isNull()).isTrue();
        assertThat(facts(shown, "features"))
                .containsExactly(
                        "색상: 차콜, 크림",
                        "파는 크기: M, L",
                        "핏: 오버핏",
                        "무게: 1,200g",
                        "소재: 겉감 나일론 100%",
                        "충전재: 오리 솜털 80%, 깃털 20%",
                        "치수: M 가슴둘레 101cm");
        assertThat(facts(shown, "notices"))
                .containsExactly(
                        "기능성 시험 성적서: 기능성 상품이 아니에요",
                        "제조자: 포근공장",
                        "제조국: 베트남",
                        "세탁 방법과 주의할 점: 찬물에 손세탁",
                        "제조연월: 2026년 9월",
                        "품질보증 기준: 소비자분쟁해결기준",
                        "A/S 책임자와 전화번호: 02-000-0000");
    }

    @Test
    @DisplayName("T-213-8 먹거리는 이름 곁에 보일 원산지가 함께 오고, 원재료마다 다르면 적은 칸을 알려 준다")
    void tellsOriginOfFood() {
        Map<String, Object> fruit = answerAll(kind("과일"));
        fruit.put("origin", "국산(충남 논산)");
        fruit.put("weight", Map.of("value", 0.5, "unit", "kg"));
        JsonNode strawberry = detail(uploadOf(kind("과일"), fruit));
        assertThat(strawberry.path("origin").path("value").asText()).isEqualTo("국산(충남 논산)");
        assertThat(facts(strawberry, "notices")).contains("원산지: 국산(충남 논산)");
        assertThat(facts(strawberry, "features")).containsExactly("담긴 양: 0.5kg", "수량과 크기: 적은 글");
        // 종류가 없어져도 적은 원산지는 이름 곁에 남는다.
        jdbc.sql("UPDATE products SET kind_id = NULL WHERE id = :id")
                .param("id", strawberry.path("id").asLong())
                .update();
        JsonNode moved =
                Browser.visit(port).get("/api/products/" + strawberry.path("id").asLong()).data();
        assertThat(moved.path("origin").path("value").asText()).isEqualTo("국산(충남 논산)");

        JsonNode ramen = detail(uploadOf(kind("라면"), answerAll(kind("라면"))));
        assertThat(ramen.path("origin").path("value").isNull()).isTrue();
        assertThat(ramen.path("origin").path("label").asText()).isEqualTo("원재료명과 함량");

        JsonNode lipstick = detail(uploadOf(kind("립스틱"), answerAll(kind("립스틱"))));
        assertThat(facts(lipstick, "notices")).anyMatch(fact -> fact.startsWith("모든 성분: "));
        assertThat(lipstick.path("origin").isNull()).isTrue();
    }

    @Test
    @DisplayName("T-213-8 올린 뒤에 묻지 않게 된 정보도 상품 화면에 남는다")
    void keepsAnswersNoLongerAsked() {
        Answer added = upload(company, product(), PHOTO);
        jdbc.sql(
                        """
                        UPDATE products SET kind_id = :kind, care = '물에 닿지 않게',
                               details = '{"scent": "무향", "certification": "해당 없음", "gone": "?"}'
                        WHERE company_id = :company
                        """)
                .param("kind", kind("이어폰"))
                .param("company", companyId)
                .update();

        JsonNode shown = detail(added);

        assertThat(facts(shown, "notices")).containsExactly("KC 인증번호: 인증 대상이 아니에요");
        assertThat(facts(shown, "features"))
                .containsExactlyInAnyOrder("소재: 오리털", "관리 방법: 물에 닿지 않게", "향: 무향");
    }

    @Test
    @DisplayName("T-213-3 법으로 알려야 하는 것이 하나라도 비면 올라가지 않고, 무엇이 비었는지 알려 준다")
    void requiresNotices() {
        for (String key : padding().keySet()) {
            for (Object blank : Arrays.asList(null, " ")) {
                Answer answer = uploadPadding(with(padding(), key, blank));
                assertRejected(answer, key + "=" + blank);
            }
        }
        Answer noCountry = uploadPadding(with(padding(), "country", ""));
        assertThat(noCountry.body().at("/error/message").asText()).contains("제조국");
        assertThat(company.get("/api/products/mine").data()).isEmpty();
    }

    @Test
    @DisplayName("T-213-3 묻지 않은 것, 목록에 없는 답, 숫자나 단위가 틀린 답은 받지 않는다")
    void rejectsWrongAnswers() {
        assertRejected(uploadPadding(with(padding(), "origin", "국산")), "묻지 않은 것");
        assertRejected(uploadPadding(with(padding(), "thickness", "아주 얇음")), "목록에 없는 답");
        assertRejected(uploadPadding(with(padding(), "thickness", "해당 없음")), "고를 수 없는 '해당 없음'");
        assertRejected(uploadPadding(with(padding(), "maker", "가".repeat(501))), "긴 글");
        assertRejected(uploadPadding(with(padding(), "maker", "포근\0공장")), "저장할 수 없는 글자");
        assertRejected(uploadPadding(with(padding(), "sizeGuide", "가".repeat(2001))), "긴 여러 줄 글");
        assertRejected(uploadPadding(with(padding(), "country", "해당 없음")), "없다고 할 수 없는 제조국");
        assertRejected(
                uploadPadding(
                        with(
                                padding(),
                                "weight",
                                Map.of("value", new BigDecimal("1e309"), "unit", "g"))),
                "너무 큰 수");
        for (Object maker : List.of(3, true, List.of("가"), Map.of("value", "가"))) {
            assertRejected(uploadPadding(with(padding(), "maker", maker)), "글이 아닌 것 " + maker);
        }
        for (Object weight :
                List.of(
                        "720g",
                        720,
                        Map.of("value", "720", "unit", "g"),
                        Map.of("value", 0, "unit", "g"),
                        Map.of("value", 1_000_001, "unit", "g"),
                        Map.of("value", 720, "unit", "근"),
                        Map.of("value", 720))) {
            assertRejected(uploadPadding(with(padding(), "weight", weight)), "무게 " + weight);
        }
        assertThat(company.get("/api/products/mine").data()).isEmpty();
        assertThat(uploadPadding(padding()).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("T-213-3 어린이제품은 KC 인증 대상이 아니라고 할 수 없다")
    void requiresCertificationForChildren() {
        Map<String, Object> product = product();
        product.put("kindId", kind("카시트"));
        product.put("options", List.of(option("검은색", null, 1)));
        Map<String, Object> details = answerAll(kind("카시트"));
        details.put("certification", "KC-TEST-101");
        product.put("details", details);
        assertThat(upload(company, product, PHOTO).status()).isEqualTo(201);
        details.put("certification", "해당 없음");
        assertRejected(upload(company, product, PHOTO), "KC 인증 없는 카시트");
    }

    @Test
    @DisplayName("T-213-6 같은 사진을 순서만 바꿔 다시 보내면 409다. 대표 사진이 달라진다")
    void sameRequestWithReorderedPhotos() {
        UUID requestId = UUID.randomUUID();
        Map<String, Object> product = product();
        assertThat(upload(company, requestId, product, List.of(PHOTO, photo(9))).status())
                .isEqualTo(201);

        assertThat(upload(company, requestId, product, List.of(photo(9), PHOTO)).errorCode())
                .isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    @DisplayName("T-213-6 답을 못 받아 다시 보내면 상품은 하나이고 처음의 답이 온다")
    void sameRequestAddsOnce() {
        UUID requestId = UUID.randomUUID();
        List<byte[]> photos = List.of(PHOTO);
        Map<String, Object> product = product();
        product.put("kindId", kind("패딩"));
        product.put("details", with(padding(), "weight", Map.of("value", 0.72, "unit", "kg")));
        product.put("tags", List.of("출근용"));
        product.put("options", List.of(option("차콜", "M", 3), option("차콜", "L", 1)));
        Answer first = upload(company, requestId, product, photos);

        Answer again = upload(company, requestId, product, photos);

        assertThat(again.status()).isEqualTo(201);
        assertThat(again.data()).isEqualTo(first.data());
        assertThat(company.get("/api/products/mine").data()).hasSize(1);

        for (List<byte[]> others :
                List.of(
                        List.of(photo(5_001)),
                        List.of(PHOTO, photo(9)),
                        List.of(photo(9), PHOTO))) {
            assertThat(upload(company, requestId, product, others).errorCode())
                    .as("바꾼 사진 %d장", others.size())
                    .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        }

        product.put("price", 80_000);
        Answer changed = upload(company, requestId, product, photos);
        assertThat(changed.status()).isEqualTo(409);
        assertThat(changed.errorCode()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        product.put("price", 90_000);
        product.put("details", with(padding(), "weight", Map.of("value", 0.8, "unit", "kg")));
        assertThat(upload(company, requestId, product, photos).status()).isEqualTo(409);
        product.put("details", with(padding(), "weight", Map.of("value", 0.72, "unit", "kg")));
        Map<String, Object> others =
                Map.of(
                        "name",
                        "다른 이름",
                        "options",
                        List.of(option("차콜", "M", 50), option("차콜", "L", 1)),
                        "description",
                        "다른 설명",
                        "kindId",
                        kind("코트"),
                        "tags",
                        List.of("가벼운"));
        others.forEach((name, value) -> {
            Map<String, Object> other = with(new HashMap<>(product), name, value);
            assertThat(upload(company, requestId, other, photos).status()).as(name).isEqualTo(409);
        });
        for (String name : List.of("material", "care", "sizeGuide")) {
            Map<String, Object> details =
                    with(padding(), "weight", Map.of("value", 0.72, "unit", "kg"));
            details.put(name, "흰색");
            Map<String, Object> other = with(new HashMap<>(product), "details", details);
            assertThat(upload(company, requestId, other, photos).status()).as(name).isEqualTo(409);
        }
        assertThat(company.get("/api/products/mine").data()).hasSize(1);

        product.put("details", with(padding(), "weight", Map.of("value", 0.72, "unit", "kg")));
        product.put("options", List.of(option("차콜", "M", 3), option("차콜", "XL", 1)));
        assertThat(upload(company, requestId, product, photos).status()).isEqualTo(409);
        product.put("options", List.of(option("차콜 / M", null, 3), option("차콜 / L", null, 1)));
        assertThat(upload(company, requestId, product, photos).status()).isEqualTo(409);

        Browser another = Browser.as(port, fixtures.member(Role.COMPANY));
        assertThat(upload(another, requestId, product, photos).status()).isEqualTo(201);
        assertThat(another.get("/api/products/mine").data()).hasSize(1);
    }

    @Test
    @DisplayName("T-213-6 같은 요청 여덟 개가 한꺼번에 와도 상품은 하나다")
    void sameRequestAtOnceAddsOnce() throws Exception {
        UUID requestId = UUID.randomUUID();
        List<Callable<Answer>> taps =
                Collections.nCopies(8, () -> upload(company, requestId, product(), List.of(PHOTO)));
        try (ExecutorService threads = Executors.newFixedThreadPool(taps.size())) {
            for (Future<Answer> tap : threads.invokeAll(taps)) {
                assertThat(tap.get().status()).isEqualTo(201);
            }
        }
        assertThat(company.get("/api/products/mine").data()).hasSize(1);
    }

    private Answer uploadPadding(Map<String, Object> details) {
        Map<String, Object> product = product();
        product.put("kindId", kind("패딩"));
        product.put("details", details);
        product.put("options", List.of(option("검은색", null, 1)));
        return upload(company, product, PHOTO);
    }

    private Answer uploadPadding(List<Map<String, Object>> options) {
        Map<String, Object> product = product();
        product.put("kindId", kind("패딩"));
        product.put("details", padding());
        product.put("options", options);
        return upload(company, product, PHOTO);
    }

    private static Map<String, Object> option(String color, String size, int stock) {
        Map<String, Object> option = new HashMap<>();
        option.put("color", color);
        option.put("size", size);
        option.put("stock", stock);
        return option;
    }

    @Test
    @DisplayName("T-281-1 색과 크기의 조합마다 재고를 따로 저장하고, 손님이 찾는 색을 옵션에서 모은다")
    void savesOptions() {
        Answer answer =
                uploadPadding(
                        List.of(
                                option("차콜", "M", 3),
                                option("차콜", "L", 0),
                                option(" 크림 ", "M", 7),
                                option("오로라", "95", 1),
                                option("네이비/화이트", "M", 2)));

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.data().path("stock").asInt()).isEqualTo(13);
        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT color || ' ' || size || ' ' || stock FROM product_options
                                        WHERE product_id = :id ORDER BY id
                                        """)
                                .param("id", answer.data().path("id").asLong())
                                .query(String.class)
                                .list())
                .containsExactly("차콜 M 3", "차콜 L 0", "크림 M 7", "오로라 95 1", "네이비/화이트 M 2");
        assertThat(
                        jdbc.sql("SELECT array_to_string(colors, ',') FROM products WHERE id = :id")
                                .param("id", answer.data().path("id").asLong())
                                .query(String.class)
                                .single())
                .isEqualTo("남색,베이지색,회색,흰색");
    }

    @Test
    @DisplayName("T-281-8 배포를 되돌린 사이에 앞의 서버가 올린 상품도 서버를 켤 때 색을 옮긴다")
    void copiesColorOfPreviousServer() {
        long colored = addAsPreviousServer("남색");
        long plain = addAsPreviousServer(null);

        flyway.migrate();

        assertThat(colorsAndOptions(colored)).containsExactly("{남색} 남색 3");
        assertThat(colorsAndOptions(plain)).containsExactly("{} - 3");
    }

    @Test
    @DisplayName("T-281-8 지금 서버가 올린 상품은 앞의 서버가 읽는 칸에도 색이 있다")
    void writesColorForPreviousServer() {
        long id =
                uploadPadding(List.of(option("검은색", "M", 1), option("흰색", "M", 1)))
                        .data()
                        .path("id")
                        .asLong();

        assertThat(
                        jdbc.sql("SELECT color FROM products WHERE id = :id")
                                .param("id", id)
                                .query(String.class)
                                .single())
                .isEqualTo("검은색");
    }

    private long addAsPreviousServer(String color) {
        long id =
                jdbc.sql(
                                """
                                INSERT INTO products (company_id, name, image_url, price, color, created_at)
                                VALUES (:company, '니트', '/knit.jpg', 1000, :color, now()) RETURNING id
                                """)
                        .param("company", fixtures.member(Role.COMPANY))
                        .param("color", color)
                        .query(Long.class)
                        .single();
        jdbc.sql("INSERT INTO product_options (product_id, stock) VALUES (:id, 3)")
                .param("id", id)
                .update();
        return id;
    }

    private List<String> colorsAndOptions(long productId) {
        return jdbc.sql(
                        """
                        SELECT concat_ws(' ', p.colors::text, coalesce(o.color, '-'), o.stock)
                        FROM products p JOIN product_options o ON o.product_id = p.id WHERE p.id = :id
                        """)
                .param("id", productId)
                .query(String.class)
                .list();
    }

    @Test
    @DisplayName("T-281-2 고를 수 없는 조합이 생기는 옵션은 받지 않는다")
    void rejectsWrongOptions() {
        assertRejected(uploadPadding(List.of(option(null, "M", 1))), "색을 꼭 고르는 종류");
        assertRejected(
                uploadPadding(List.of(option("검은색", "M", 1), option("흰색", null, 1))),
                "크기가 없는 조합이 섞임");
        assertRejected(
                uploadPadding(List.of(option("검은색", "M", 1), option("검은색", " M ", 1))), "같은 조합");
        assertRejected(uploadPadding(List.of(option("검은색", "M", 0))), "모두 품절");
        assertRejected(uploadPadding(List.of(option("검은색", "M", -1))), "0보다 작은 재고");
        assertRejected(uploadPadding(List.of(option("검은색", "M", 100_001))), "너무 많은 재고");
        assertRejected(uploadPadding(List.of(option("가".repeat(31), "M", 1))), "긴 색");
        assertRejected(uploadPadding(List.of(option("검은\0색", "M", 1))), "저장할 수 없는 글자");
        assertRejected(
                uploadPadding(
                        IntStream.range(0, 101)
                                .mapToObj(size -> option("검은색", "" + size, 1))
                                .toList()),
                "조합 101개");

        Map<String, Object> rice = product();
        rice.put("kindId", kind("쌀"));
        rice.put("details", Map.of());
        for (Map<String, Object> option : List.of(option(null, "M", 1), option("흰색", null, 1))) {
            rice.put("options", List.of(option));
            assertThat(upload(company, rice, PHOTO).body().at("/error/message").asText())
                    .contains("색과 크기");
        }
        assertThat(company.get("/api/products/mine").data()).isEmpty();
    }

    /** 이 종류에 묻는 것들의 이름. */
    private List<String> asked(Long kindId) {
        JsonNode form =
                company.get("/api/products/form" + (kindId == null ? "" : "?kindId=" + kindId))
                        .data();
        return Stream.of("features", "notices")
                .flatMap(part -> StreamSupport.stream(form.path(part).spliterator(), false))
                .map(question -> question.path("key").asText())
                .toList();
    }

    /** 이 종류에 꼭 적을 것을 모두 채운 답. */
    private Map<String, Object> answerAll(long kindId) {
        Map<String, Object> answers = new HashMap<>();
        company.get("/api/products/form?kindId=" + kindId)
                .data()
                .path("notices")
                .forEach(question -> answers.put(question.path("key").asText(), answer(question)));
        return answers;
    }

    private static Object answer(JsonNode question) {
        if (question.path("key").asText().equals("service")) return "02-000-0000";
        if (!question.path("none").isNull()) {
            return "해당 없음";
        }
        return switch (question.path("type").asText()) {
            case "NUMBER" -> Map.of("value", 1, "unit", question.at("/units/0").asText());
            case "CHOICE" -> question.at("/options/0").asText();
            default -> "적은 글";
        };
    }

    private boolean inDictionary(String word) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM search_words WHERE word = :word)")
                .param("word", word)
                .query(Boolean.class)
                .single();
    }

    private JsonNode detail(Answer added) {
        return Browser.visit(port).get("/api/products/" + added.data().path("id").asLong()).data();
    }

    private static List<String> facts(JsonNode shown, String table) {
        return shown.path(table)
                .valueStream()
                .map(fact -> fact.path("label").asText() + ": " + fact.path("value").asText())
                .toList();
    }

    private Answer uploadOf(long kindId, Map<String, Object> details) {
        Map<String, Object> product = product();
        product.put("kindId", kindId);
        product.put("details", details);
        return upload(company, product, PHOTO);
    }

    private static void assertRejected(Answer answer, String what) {
        assertThat(answer.status()).as(what).isEqualTo(400);
        assertThat(answer.errorCode()).as(what).isEqualTo("VALIDATION_ERROR");
    }

    private Map<String, Object> product() {
        Map<String, Object> product = new HashMap<>();
        // 목록 밖 상품은 검수 대기다. 즉시 공개를 확인할 때는 등록된 종류를 고른다.
        product.put("kindId", kind("반려동물옷"));
        product.put("name", " 숏 패딩 ");
        product.put("price", 90_000);
        product.put("options", List.of(option(null, null, 5)));
        product.put("details", details());
        return product;
    }

    /** 반려동물옷의 필수 고시와 비워도 되는 소재. */
    private static Map<String, Object> details() {
        Map<String, Object> details = new HashMap<>();
        details.put("material", " 오리털 ");
        details.put("petKind", " ");
        details.put("modelName", "해당 없음");
        details.put("certification", "해당 없음");
        details.put("country", "대한민국");
        details.put("maker", "포근공장");
        details.put("service", "02-000-0000");
        return details;
    }

    /** 패딩에 꼭 적을 것. */
    private static Map<String, Object> padding() {
        Map<String, Object> details = new HashMap<>();
        details.put("material", "겉감 나일론 100%");
        details.put("filling", "오리 솜털 80%, 깃털 20%");
        details.put("functionProof", "해당 없음");
        details.put("sizeGuide", "M 가슴둘레 101cm");
        details.put("care", "찬물에 손세탁");
        details.put("maker", "포근공장");
        details.put("country", "베트남");
        details.put("madeOn", "2026년 9월");
        details.put("warranty", "소비자분쟁해결기준");
        details.put("service", "02-000-0000");
        return details;
    }

    private static Map<String, Object> with(
            Map<String, Object> details, String key, Object answer) {
        details.put(key, answer);
        return details;
    }

    private static List<String> kindsCalled(JsonNode choices, String word) {
        return choices.path("kinds")
                .valueStream()
                .filter(kind -> kind.path("words").toString().contains("\"" + word + "\""))
                .map(kind -> kind.path("name").asText())
                .toList();
    }

    private long kind(String name) {
        return jdbc.sql("SELECT id FROM product_kinds WHERE name = :name")
                .param("name", name)
                .query(Long.class)
                .single();
    }

    private static Answer upload(Browser who, Map<String, Object> product, byte[] photo) {
        return upload(who, product, List.of(photo));
    }

    private static Answer upload(Browser who, Map<String, Object> product, List<byte[]> photos) {
        return upload(who, UUID.randomUUID(), product, photos);
    }

    private static Answer upload(
            Browser who, UUID requestId, Map<String, Object> product, List<byte[]> photos) {
        return who.postWithFiles(requestId, "/api/products", "product", product, "images", photos);
    }

    private HttpResponse<byte[]> image(String path) throws Exception {
        return HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                                .build(),
                        BodyHandlers.ofByteArray());
    }

    /** JPEG로 시작하는 파일. */
    private static byte[] photo(int size) {
        byte[] photo = new byte[size];
        Arrays.fill(photo, (byte) 7);
        photo[0] = (byte) 0xFF;
        photo[1] = (byte) 0xD8;
        photo[2] = (byte) 0xFF;
        return photo;
    }
}
