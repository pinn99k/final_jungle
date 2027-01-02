package com.tcomuse.product;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Base64;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 미리보기에만 쓰는 AI 서버. 파일은 Base64 문자열 하나로 주고받는다. */
@Component
class ProductPreviewClient {
    private static final Logger log = LoggerFactory.getLogger(ProductPreviewClient.class);

    static final int READ_TIMEOUT_MS = 180_000;
    private static final int MAX_RESPONSE = 4 * ((ProductGlb.MAX_BYTES + 2) / 3) + 256;

    private final String baseUrl;
    private final ObjectMapper json;

    ProductPreviewClient(@Value("${app.ai-engine.url:}") String baseUrl, ObjectMapper json) {
        this.baseUrl = baseUrl.strip();
        this.json = json;
    }

    byte[] request(Map<String, ?> body) {
        if (baseUrl.isBlank()) {
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
        try {
            return post(json.writeValueAsBytes(body));
        } catch (IOException | IllegalArgumentException e) {
            // 파싱 예외에는 상품 데이터가 들어갈 수 있다.
            log.warn("상품 3D 미리보기 실패: {}", e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
    }

    private byte[] post(byte[] request) throws IOException {
        URI uri = URI.create(baseUrl + (baseUrl.endsWith("/") ? "" : "/") + "product-models");
        if (!uri.isAbsolute()
                || !(uri.toURL().openConnection() instanceof HttpURLConnection connection)) {
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
        try {
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(request.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(request);
            }
            int status = connection.getResponseCode();
            if (status == 422) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "상품 사진을 확인해 주세요.");
            }
            if (status != 200 || connection.getContentLengthLong() > MAX_RESPONSE) {
                throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
            }
            try (InputStream in = connection.getInputStream()) {
                return decode(in.readNBytes(MAX_RESPONSE + 1));
            }
        } finally {
            connection.disconnect();
        }
    }

    private byte[] decode(byte[] data) throws IOException {
        if (data.length > MAX_RESPONSE) {
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
        JsonNode response =
                json.reader()
                        .with(
                                DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                                DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readTree(data);
        if (response == null || !response.path("model").isTextual()) {
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
        byte[] bytes = Base64.getDecoder().decode(response.get("model").textValue());
        if (bytes.length > ProductGlb.MAX_BYTES) {
            throw new BusinessException(ErrorCode.MODEL_UNAVAILABLE);
        }
        return bytes;
    }
}
