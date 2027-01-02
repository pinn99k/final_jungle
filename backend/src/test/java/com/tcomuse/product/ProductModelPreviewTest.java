package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class ProductModelPreviewTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<MultipartFile> PHOTOS = List.of(photo(0), photo(1), photo(2));

    private static MultipartFile photo(int index) {
        return new MockMultipartFile(
                "images", new byte[] {(byte) 255, (byte) 216, (byte) 255, (byte) index});
    }

    @Test
    @DisplayName("T-319-30 네 장 복원이 오래 걸려도 서버가 180초까지 기다린다")
    void previewReadTimeout() {
        assertThat(ProductPreviewClient.READ_TIMEOUT_MS).isEqualTo(180_000);
    }

    @Test
    @DisplayName("T-319-5, T-319-26 세 장과 네 장을 순서대로 한 번에 보내고 검증한 GLB만 받는다")
    void sendsAllViews() throws Exception {
        var body = new AtomicReference<byte[]>();
        var answer = new AtomicReference<>(JSON.writeValueAsBytes(Map.of("model", triangle())));
        var status = new AtomicReference<>(200);
        var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext(
                "/product-models",
                exchange -> {
                    body.set(exchange.getRequestBody().readAllBytes());
                    byte[] bytes = answer.get();
                    exchange.sendResponseHeaders(status.get(), 0);
                    try (var out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        server.start();
        try {
            var preview =
                    new ProductModelPreview(
                            new ProductPreviewClient(
                                    "http://localhost:" + server.getAddress().getPort() + "/",
                                    JSON));
            var result = preview.generate(PHOTOS);
            assertThat(result.model()).isEqualTo(triangle());
            var images = JSON.readTree(body.get()).path("images");
            assertThat(images.size()).isEqualTo(3);
            for (int i = 0; i < 3; i++) {
                assertThat(images.get(i).binaryValue()).isEqualTo(PHOTOS.get(i).getBytes());
            }
            assertThat(JSON.readTree(body.get()).has("silhouette")).isFalse();
            assertThat(preview.generate(PHOTOS, true).model()).isEqualTo(triangle());
            assertThat(JSON.readTree(body.get()).path("silhouette").asBoolean()).isTrue();
            var four = new ArrayList<>(PHOTOS);
            four.add(photo(3));
            assertThat(preview.generate(four).model()).isEqualTo(triangle());
            var views = JSON.readTree(body.get()).path("images");
            assertThat(views.size()).isEqualTo(4);
            for (int i = 0; i < 4; i++) {
                assertThat(views.get(i).binaryValue()).isEqualTo(four.get(i).getBytes());
            }
            for (byte[] error :
                    List.of(
                            new byte[0],
                            JSON.writeValueAsBytes(
                                    Map.of(
                                            "model",
                                            Arrays.copyOf(
                                                    result.model(), result.model().length - 1))),
                            JSON.writeValueAsBytes(Map.of("model", "!")),
                            JSON.writeValueAsBytes(
                                    Map.of("model", triangle(" ,\"uri\":\"other.bin\""))),
                            "{}".getBytes(StandardCharsets.UTF_8),
                            new byte[1_400_000])) {
                answer.set(error);
                fails(preview, PHOTOS, ErrorCode.MODEL_UNAVAILABLE);
            }
            answer.set(new byte[0]);
            status.set(422);
            fails(preview, PHOTOS, ErrorCode.VALIDATION_ERROR);
            status.set(503);
            fails(preview, PHOTOS, ErrorCode.MODEL_UNAVAILABLE);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("T-319-5 JPEG 세 장 또는 네 장을 받으며 AI 서버 주소가 비어 있으면 미리보기를 중단한다")
    void unavailable() {
        var preview = new ProductModelPreview(new ProductPreviewClient("", JSON));
        fails(preview, PHOTOS, ErrorCode.MODEL_UNAVAILABLE);
        fails(preview, PHOTOS.subList(0, 2), ErrorCode.VALIDATION_ERROR);
        var photos = new ArrayList<>(PHOTOS);
        photos.add(photo(3));
        fails(preview, photos, ErrorCode.MODEL_UNAVAILABLE);
        photos.set(3, new MockMultipartFile("images", new byte[] {1}));
        fails(preview, photos, ErrorCode.VALIDATION_ERROR);
        photos.set(3, photo(3));
        photos.add(photo(4));
        fails(preview, photos, ErrorCode.VALIDATION_ERROR);
        photos.removeLast();
        photos.removeLast();
        photos.set(1, new MockMultipartFile("images", new byte[] {1}));
        fails(preview, photos, ErrorCode.VALIDATION_ERROR);
    }

    private static void fails(
            ProductModelPreview preview, List<MultipartFile> photos, ErrorCode code) {
        assertThatThrownBy(() -> preview.generate(photos))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.errorCode()).isEqualTo(code));
    }

    @Test
    @DisplayName("T-319-6 GLB의 크기, 외부 주소, 정점 범위, 삼각형 번호를 확인한다")
    void rejectsMalformedModels() {
        assertThat(ProductGlb.valid(triangle())).isTrue();
        assertThat(ProductGlb.valid(triangle(",\"uri\":\"https://example.invalid/file.bin\"")))
                .isFalse();
        assertThat(ProductGlb.valid(triangle(",\"byteLength\":92"))).isFalse();
        assertThat(ProductGlb.valid(new byte[1024 * 1024 + 1])).isFalse();
        byte[] bytes = triangle();
        ByteBuffer binary = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        binary.putShort(bytes.length - 8, (short) 3);
        assertThat(ProductGlb.valid(bytes)).isFalse();
        binary.putShort(bytes.length - 8, (short) 0);
        binary.putFloat(bytes.length - 92, Float.NaN);
        assertThat(ProductGlb.valid(bytes)).isFalse();
        binary.putFloat(bytes.length - 92, 0);
        binary.putInt(12, Integer.MAX_VALUE);
        assertThat(ProductGlb.valid(bytes)).isFalse();
    }

    static byte[] triangle() {
        return triangle("");
    }

    /** AI 엔진이 만드는 형식의 정점 세 개, 삼각형 하나. */
    private static byte[] triangle(String bufferFields) {
        String json =
                """
                {"asset":{"version":"2.0","generator":"SALGU"},"scene":0,
                "scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"buffers":[{"byteLength":92%s}],
                "bufferViews":[
                  {"buffer":0,"byteOffset":0,"byteLength":36,"target":34962},
                  {"buffer":0,"byteOffset":36,"byteLength":36,"target":34962},
                  {"buffer":0,"byteOffset":72,"byteLength":12,"target":34962},
                  {"buffer":0,"byteOffset":84,"byteLength":6,"target":34963}],
                "accessors":[
                  {"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
                  {"bufferView":1,"componentType":5126,"count":3,"type":"VEC3"},
                  {"bufferView":2,"componentType":5121,"count":3,"type":"VEC4","normalized":true},
                  {"bufferView":3,"componentType":5123,"count":3,"type":"SCALAR"}],
                "materials":[{"doubleSided":true,"pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":0.86}}],
                "meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"COLOR_0":2},"indices":3,"material":0}]}]}
                """
                        .formatted(bufferFields);
        json += " ".repeat((4 - json.length() % 4) % 4);
        int size = 28 + json.length() + 92;
        ByteBuffer data = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46546c67).putInt(2).putInt(size).putInt(json.length()).putInt(0x4e4f534a);
        data.put(json.getBytes(StandardCharsets.US_ASCII)).putInt(92).putInt(0x004e4942);
        data.putFloat(0)
                .putFloat(0)
                .putFloat(0)
                .putFloat(1)
                .putFloat(0)
                .putFloat(0)
                .putFloat(0)
                .putFloat(1)
                .putFloat(0);
        for (int i = 0; i < 3; i++) data.putFloat(0).putFloat(0).putFloat(1);
        data.putInt(-1).putInt(-1).putInt(-1);
        data.putShort((short) 0).putShort((short) 1).putShort((short) 2).putShort((short) 0);
        return data.array();
    }
}
