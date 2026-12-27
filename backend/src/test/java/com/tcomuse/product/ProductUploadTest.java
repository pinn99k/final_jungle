package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.auth.Role;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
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
import java.util.stream.StreamSupport;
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
        assertThat(photo.headers().firstValue("Cache-Control").orElse("")).contains("max-age");
        assertThat(image("/api/products/images/" + UUID.randomUUID()).statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("T-38 이름, 사진, 가격, 재고가 없거나 잘못되면 올라가지 않는다")
    void rejectsWrongValues() {
        for (String missing : List.of("name", "price", "stock")) {
            Map<String, Object> product = product();
            product.remove(missing);
            assertRejected(upload(company, product, PHOTO), missing + " 없음");
        }
        Map<String, Object> wrong =
                Map.of("name", " ", "price", 0, "stock", -1, "care", "가".repeat(501));
        wrong.forEach((name, value) -> {
            Map<String, Object> product = product();
            product.put(name, value);
            assertRejected(upload(company, product, PHOTO), name);
        });
        assertRejected(upload(company, product(), null), "사진 없음");
        assertRejected(upload(company, product(), new byte[0]), "빈 사진");
        assertRejected(
                upload(company, product(), "<svg onload=x>".getBytes(StandardCharsets.UTF_8)),
                "사진이 아닌 파일");
        assertRejected(upload(company, product(), photo(1024 * 1024 + 1)), "1MB가 넘는 사진");
        assertThat(company.get("/api/products/mine").data()).isEmpty();
    }

    @Test
    @DisplayName("T-38 기업만 상품을 올린다")
    void onlyCompany() {
        for (Role role : List.of(Role.BUYER, Role.SHOWHOST, Role.ADMIN)) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(upload(other, product(), PHOTO).status()).as("%s", role).isEqualTo(403);
        }
        assertThat(upload(Browser.visit(port), product(), PHOTO).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("T-72 종류와 색은 목록에서 고르고, 같은 뜻의 태그는 한 가지로 저장한다")
    void savesSearchFields() {
        JsonNode choices = company.get("/api/products/choices").data();
        long padding =
                StreamSupport.stream(choices.path("kinds").spliterator(), false)
                        .filter(kind -> kind.path("name").asText().equals("패딩"))
                        .findFirst()
                        .orElseThrow()
                        .path("id")
                        .asLong();
        assertThat(choices.path("colors").toString()).contains("검은색").doesNotContain("블랙");

        Map<String, Object> product = product();
        product.put("kindId", padding);
        product.put("color", "검은색");
        product.put("tags", List.of("오피스 룩", "출근용", "Goose Down", " "));
        assertThat(upload(company, product, PHOTO).status()).isEqualTo(201);

        assertThat(
                        jdbc.sql(
                                        """
                                        SELECT kind_id || '|' || color || '|' || array_to_string(tags, ',')
                                        FROM products WHERE company_id = :company
                                        """)
                                .param("company", companyId)
                                .query(String.class)
                                .single())
                .isEqualTo(padding + "|검은색|출근용,goosedown");

        Map.of("kindId", 999_999, "color", "블랙", "tags", Collections.nCopies(11, "태그"))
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

    private boolean inDictionary(String word) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM search_words WHERE word = :word)")
                .param("word", word)
                .query(Boolean.class)
                .single();
    }

    private static void assertRejected(Answer answer, String what) {
        assertThat(answer.status()).as(what).isEqualTo(400);
        assertThat(answer.errorCode()).as(what).isEqualTo("VALIDATION_ERROR");
    }

    private static Map<String, Object> product() {
        Map<String, Object> product = new HashMap<>();
        product.put("name", " 숏 패딩 ");
        product.put("price", 90_000);
        product.put("stock", 5);
        product.put("material", "오리털");
        product.put("care", " ");
        return product;
    }

    private static Answer upload(Browser who, Map<String, Object> product, byte[] photo) {
        return who.postWithFile("/api/products", "product", product, "image", photo);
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
