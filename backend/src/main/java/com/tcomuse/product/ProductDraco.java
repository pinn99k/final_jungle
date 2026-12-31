package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** V11 고정밀 내보내기 형식. 모양 한 개와 색상·재질·법선 텍스처를 한 파일에 담는다. */
final class ProductDraco {
    private static final JsonMapper JSON = new JsonMapper();

    private ProductDraco() {}

    static boolean valid(JsonNode json, ByteBuffer data) throws IOException {
        JsonNode accessors = json.path("accessors");
        int indices = accessors.path(0).path("count").asInt();
        int vertices = accessors.path(1).path("count").asInt();
        if (indices < 3
                || indices > 3_600_000
                || indices % 3 != 0
                || vertices < 3
                || vertices > 600_000) return false;
        if (!(json instanceof ObjectNode root) || !accessors.isArray() || accessors.size() != 5)
            return false;
        for (JsonNode accessor : accessors) {
            if (!(accessor instanceof ObjectNode a)) return false;
            int dimensions =
                    switch (a.path("type").asText()) {
                        case "SCALAR" -> 1;
                        case "VEC2" -> 2;
                        case "VEC3" -> 3;
                        case "VEC4" -> 4;
                        default -> 0;
                    };
            for (String key : List.of("min", "max")) {
                JsonNode range = a.remove(key);
                if (range == null || !range.isArray() || range.size() != dimensions) return false;
                for (JsonNode n : range)
                    if (!n.isNumber() || !(Math.abs(n.doubleValue()) <= 600_000)) return false;
            }
        }
        for (String key : List.of("nodes", "materials", "images", "meshes")) {
            for (JsonNode item : json.path(key)) {
                if (!(item instanceof ObjectNode obj)) return false;
                if (obj.has("name") && !obj.remove("name").isTextual()) return false;
                if (key.equals("meshes") && obj.has("extras")) {
                    JsonNode extras = obj.remove("extras");
                    if (extras.size() != 1 || !extras.path("name").isTextual()) return false;
                }
            }
        }
        JsonNode views = root.remove("bufferViews");
        if (views == null
                || !views.isArray()
                || views.size() != 4
                || !json.equals(layout(data.remaining(), indices, vertices))) return false;
        int start = data.position();
        for (int i = 0; i < views.size(); i++) {
            JsonNode block = views.get(i);
            int size = block.path("byteLength").asInt();
            if (size < 16
                    || size > data.remaining()
                    || !block.equals(
                            JSON.createObjectNode()
                                    .put("buffer", 0)
                                    .put("byteOffset", data.position() - start)
                                    .put("byteLength", size))) return false;
            if (i == 0) {
                if (!meshHeader(data.slice(data.position(), size), vertices, indices / 3))
                    return false;
            } else if (!image(data, size, i == 3 ? "PNG" : "JPEG")) return false;
            int padded = (size + 3) / 4 * 4;
            if (padded > data.remaining()) return false;
            data.position(data.position() + padded);
        }
        return !data.hasRemaining();
    }

    // Draco 2.2 삼각형 메시의 Edgebreaker 헤더. 이음매에서 정점이 나뉘기 전의 개수를 읽는다.
    private static boolean meshHeader(ByteBuffer mesh, int vertices, int faces) {
        for (byte b : new byte[] {'D', 'R', 'A', 'C', 'O', 2, 2, 1, 1, 0, 0, 0}) {
            if (mesh.get() != b) return false;
        }
        int points = count(mesh);
        return points >= 3 && points <= vertices && count(mesh) == faces;
    }

    private static int count(ByteBuffer data) {
        int result = 0;
        for (int shift = 0; shift <= 14 && data.hasRemaining(); shift += 7) {
            int b = Byte.toUnsignedInt(data.get());
            result |= (b & 127) << shift;
            if (b < 128) return result;
        }
        return -1;
    }

    private static boolean image(ByteBuffer data, int size, String type) throws IOException {
        var bytes = new ByteArrayInputStream(data.array(), data.position(), size);
        try (var stream = new MemoryCacheImageInputStream(bytes)) {
            ImageReader reader = ImageIO.getImageReadersByFormatName(type).next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                return width > 0 && width <= 2048 && height > 0 && height <= 2048;
            } finally {
                reader.dispose();
            }
        }
    }

    // 가변 길이와 이름을 제외하고 정확히 대조해 URI·추가 장면·다른 확장은 받지 않는다.
    private static JsonNode layout(int bytes, int indices, int vertices) throws IOException {
        return JSON.readTree(
                """
                {
                  "asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
                  "buffers":[{"byteLength":%d}],
                  "accessors":[
                    {"componentType":5125,"count":%d,"type":"SCALAR"},
                    {"componentType":5126,"count":%d,"type":"VEC3"},
                    {"componentType":5126,"count":%d,"type":"VEC2"},
                    {"componentType":5126,"count":%d,"type":"VEC3"},
                    {"componentType":5120,"normalized":true,"count":%d,"type":"VEC4"}],
                  "images":[{"mimeType":"image/jpeg","bufferView":1},{"mimeType":"image/jpeg","bufferView":2},{"mimeType":"image/png","bufferView":3}],
                  "textures":[{"source":0},{"source":1},{"source":2}],
                  "materials":[{"pbrMetallicRoughness":{"baseColorFactor":[1,1,1,1],"baseColorTexture":{"index":0},"metallicFactor":1,"roughnessFactor":1,"metallicRoughnessTexture":{"index":1}},"normalTexture":{"index":2,"scale":1},"doubleSided":false}],
                  "meshes":[{"primitives":[{"attributes":{"POSITION":1,"NORMAL":3,"TANGENT":4,"TEXCOORD_0":2},"indices":0,"material":0,"mode":4,
                    "extensions":{"KHR_draco_mesh_compression":{"bufferView":0,"attributes":{"POSITION":0,"TEXCOORD_0":1,"NORMAL":2,"TANGENT":3}}}}]}],
                  "extensionsRequired":["KHR_mesh_quantization","KHR_draco_mesh_compression"],
                  "extensionsUsed":["KHR_mesh_quantization","KHR_draco_mesh_compression"]
                }
                """
                        .formatted(bytes, indices, vertices, vertices, vertices, vertices));
    }
}
