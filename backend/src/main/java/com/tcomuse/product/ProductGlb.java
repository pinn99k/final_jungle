package com.tcomuse.product;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 생성 미리보기와 등록 파일의 GLB 헤더 및 내부 버퍼를 확인한다. */
final class ProductGlb {
    static final int MAX_BYTES = 1024 * 1024;
    static final int MAX_DRACO_BYTES = 8 * MAX_BYTES;
    private static final JsonMapper JSON =
            JsonMapper.builder()
                    .enable(
                            DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                            DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    private ProductGlb() {}

    static boolean valid(byte[] bytes) {
        return valid(bytes, false, true);
    }

    static boolean validUpload(byte[] bytes, int photos) {
        return valid(bytes, photos >= 1, photos >= 3);
    }

    private static boolean valid(byte[] bytes, boolean draco, boolean generated) {
        if (bytes.length < 28 || bytes.length > (draco ? MAX_DRACO_BYTES : MAX_BYTES)) {
            return false;
        }
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (data.getInt() != 0x46546c67 || data.getInt() != 2 || data.getInt() != bytes.length) {
            return false;
        }
        int length = data.getInt();
        if (length <= 0
                || length > 8192
                || length % 4 != 0
                || length > bytes.length - 28
                || data.getInt() != 0x4e4f534a) {
            return false;
        }
        int binary = bytes.length - 28 - length;
        data.position(20 + length);
        if (data.getInt() != binary || data.getInt() != 0x004e4942) {
            return false;
        }
        // GLB의 JSON은 UTF-8이다. 파서가 UTF-16/32로 자동 감지할 수 있는 입력은 받지 않는다.
        for (int i = 20; i < 20 + length; i++) {
            if (bytes[i] == 0) return false;
        }
        try {
            JsonNode json = JSON.readTree(bytes, 20, length);
            if (json == null
                    || !(json.path("asset") instanceof ObjectNode asset)
                    || !(json.path("accessors").path(0) instanceof ObjectNode positions)) {
                return false;
            }
            for (String name : new String[] {"generator", "copyright"}) {
                if (asset.has(name) && !asset.remove(name).isTextual()) {
                    return false;
                }
            }
            if (json.has("extensionsRequired")) {
                return draco && ProductDraco.valid(json, data);
            }
            if (!generated || bytes.length > MAX_BYTES) return false;
            int n = positions.path("count").asInt();
            int indices = json.path("accessors").path(3).path("count").asInt();
            if (n < 3
                    || n >= 65535
                    || indices < 3
                    || indices > MAX_BYTES / 2
                    || indices % 3 != 0
                    || binary != 28 * n + (2 * indices + 3) / 4 * 4) {
                return false;
            }
            JsonNode min = positions.remove("min");
            JsonNode max = positions.remove("max");
            return json.equals(layout(n, indices, binary)) && geometry(data, n, indices, min, max);
        } catch (IOException e) {
            return false;
        }
    }

    // 외부 주소, 압축 확장, 추가 버퍼를 해석할 필요가 없도록 허용하는 구조와 정확히 비교한다.
    private static JsonNode layout(int n, int indices, int binary) throws IOException {
        return JSON.readTree(
                """
                {
                  "asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
                  "buffers":[{"byteLength":%d}],
                  "bufferViews":[
                    {"buffer":0,"byteOffset":0,"byteLength":%d,"target":34962},
                    {"buffer":0,"byteOffset":%d,"byteLength":%d,"target":34962},
                    {"buffer":0,"byteOffset":%d,"byteLength":%d,"target":34962},
                    {"buffer":0,"byteOffset":%d,"byteLength":%d,"target":34963}],
                  "accessors":[
                    {"bufferView":0,"componentType":5126,"count":%d,"type":"VEC3"},
                    {"bufferView":1,"componentType":5126,"count":%d,"type":"VEC3"},
                    {"bufferView":2,"componentType":5121,"count":%d,"type":"VEC4","normalized":true},
                    {"bufferView":3,"componentType":5123,"count":%d,"type":"SCALAR"}],
                  "materials":[{"doubleSided":true,"pbrMetallicRoughness":{"metallicFactor":0,"roughnessFactor":0.86}}],
                  "meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"COLOR_0":2},"indices":3,"material":0}]}]
                }
                """
                        .formatted(
                                binary,
                                12 * n,
                                12 * n,
                                12 * n,
                                24 * n,
                                4 * n,
                                28 * n,
                                2 * indices,
                                n,
                                n,
                                n,
                                indices));
    }

    private static boolean geometry(
            ByteBuffer data, int n, int indices, JsonNode min, JsonNode max) {
        if (min == null
                || max == null
                || !min.isArray()
                || !max.isArray()
                || min.size() != 3
                || max.size() != 3) {
            return false;
        }
        float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] high = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 3 * n; i++) {
            float value = data.getFloat();
            if (!Float.isFinite(value) || Math.abs(value) > 1000) return false;
            low[i % 3] = Math.min(low[i % 3], value);
            high[i % 3] = Math.max(high[i % 3], value);
        }
        for (int i = 0; i < 3; i++) {
            if (!min.get(i).isNumber()
                    || !max.get(i).isNumber()
                    || min.get(i).floatValue() != low[i]
                    || max.get(i).floatValue() != high[i]) return false;
        }
        if (high[1] <= low[1] || (high[0] <= low[0] && high[2] <= low[2])) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            float x = data.getFloat(), y = data.getFloat(), z = data.getFloat();
            float norm = x * x + y * y + z * z;
            if (!Float.isFinite(norm) || Math.abs(norm - 1) > 0.001f) return false;
        }
        data.position(data.position() + 4 * n);
        for (int i = 0; i < indices; i++) {
            if (Short.toUnsignedInt(data.getShort()) >= n) return false;
        }
        return true;
    }
}
