package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

/** 진짜 AWS 대신 S3처럼 답하는 작은 서버에 붙인다. */
class S3ProductImagesTest {

    private static final Pattern KEY = Pattern.compile("<Key>(.*?)</Key>");

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private volatile int broken = 0;
    private HttpServer server;
    private S3ProductImages images;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().getPath();
                    byte[] sent = exchange.getRequestBody().readAllBytes();
                    int status = 200;
                    byte[] answer = new byte[0];
                    if (broken != 0) {
                        status = broken;
                        answer = error("AccessDenied");
                    } else if (exchange.getRequestMethod().equals("PUT")) {
                        objects.put(path, sent);
                    } else if (exchange.getRequestMethod().equals("POST")) {
                        KEY.matcher(new String(sent, StandardCharsets.UTF_8))
                                .results()
                                .forEach(key -> objects.remove("/photos/" + key.group(1)));
                        answer = "<DeleteResult/>".getBytes(StandardCharsets.UTF_8);
                    } else if (objects.containsKey(path)) {
                        answer = objects.get(path);
                    } else {
                        status = 404;
                        answer = error("NoSuchKey");
                    }
                    exchange.sendResponseHeaders(status, answer.length == 0 ? -1 : answer.length);
                    exchange.getResponseBody().write(answer);
                    exchange.close();
                });
        server.start();
        images =
                new S3ProductImages(
                        S3Client.builder()
                                .region(Region.AP_NORTHEAST_2)
                                .endpointOverride(
                                        URI.create(
                                                "http://localhost:"
                                                        + server.getAddress().getPort()))
                                // 시험 HTTP 서버는 S3의 aws-chunked 전송 형식을 풀지 않는다.
                                .serviceConfiguration(
                                        S3Configuration.builder()
                                                .pathStyleAccessEnabled(true)
                                                .chunkedEncodingEnabled(false)
                                                .build())
                                .credentialsProvider(
                                        StaticCredentialsProvider.create(
                                                AwsBasicCredentials.create("test", "test")))
                                .httpClientBuilder(UrlConnectionHttpClient.builder())
                                .build(),
                        "photos");
    }

    @AfterEach
    void stop() {
        images.close();
        server.stop(0);
    }

    @Test
    @DisplayName("T-39 사진은 권한이 있는 products 폴더에 저장되고, 없는 사진은 비어 있다")
    void savesAndFinds() {
        UUID id = UUID.randomUUID();

        images.save(ProductFile.photo(id), new byte[] {1, 2, 3});

        assertThat(objects).containsOnlyKeys("/photos/products/" + id + ".jpg");
        assertThat(images.find(ProductFile.photo(UUID.randomUUID()))).isEmpty();
    }

    @Test
    @DisplayName("T-319-7 같은 번호의 사진과 GLB를 따로 읽고 실패 시 모두 치운다")
    void sidecar() {
        UUID id = UUID.randomUUID();
        ProductFile photo = ProductFile.photo(id);
        ProductFile model = ProductFile.model(id);
        images.save(photo, new byte[] {1});
        images.save(model, new byte[] {2});
        assertThat(objects)
                .containsOnlyKeys(
                        "/photos/products/" + id + ".jpg", "/photos/products/" + id + ".glb");
        assertThat(images.find(model).orElseThrow()).containsExactly(2);
        assertThat(images.find(photo).orElseThrow()).containsExactly(1);
        images.delete(List.of(photo, model));
        assertThat(objects).isEmpty();
    }

    @Test
    @DisplayName("T-39 S3가 거절하면 사진을 저장하지 못했다고 알린다")
    void tellsWhenRefused() {
        broken = 403;
        assertUnavailable(() -> images.save(ProductFile.photo(UUID.randomUUID()), new byte[] {1}));
        assertThat(images.find(ProductFile.photo(UUID.randomUUID())))
                .as("목록 권한이 없으면 없는 사진도 403이다")
                .isEmpty();

        broken = 500;
        assertUnavailable(() -> images.find(ProductFile.photo(UUID.randomUUID())));
    }

    @Test
    @DisplayName("T-213-9 쓰지 않게 된 사진만 치우고, S3가 거절해도 오류를 내지 않는다")
    void deletes() {
        List<ProductFile> ids =
                Stream.generate(UUID::randomUUID).limit(3).map(ProductFile::photo).toList();
        ids.forEach(id -> images.save(id, new byte[] {1}));

        images.delete(ids.subList(0, 2));

        assertThat(objects).containsOnlyKeys("/photos/products/" + ids.get(2).id() + ".jpg");
        broken = 403;
        images.delete(ids);
        assertThat(objects).hasSize(1);
    }

    private static void assertUnavailable(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.IMAGE_UNAVAILABLE));
    }

    private static byte[] error(String code) {
        return ("<Error><Code>" + code + "</Code><Message>x</Message></Error>")
                .getBytes(StandardCharsets.UTF_8);
    }
}
