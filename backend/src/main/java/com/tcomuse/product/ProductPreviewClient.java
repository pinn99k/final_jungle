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

    enum Endpoint {
        MODEL(
                "product-models",
                "model",
                READ_TIMEOUT_MS,
                ProductGlb.MAX_BYTES,
                ErrorCode.MODEL_UNAVAILABLE,
                "상품 사진을 확인해 주세요."),
        VOICE(
                "presenter-voice",
                "audio",
                20000,
                PresenterVoice.MAX_BYTES,
                ErrorCode.VOICE_UNAVAILABLE,
                "대본 한 줄을 확인해 주세요.");

        final String path;
        final String field;
        final int readTimeout;
        final int maxResponse;
        final int maxBytes;
        final ErrorCode unavailable;
        final String inputError;

        Endpoint(
                String path,
                String field,
                int readTimeout,
                int maxBytes,
                ErrorCode unavailable,
                String inputError) {
            this.path = path;
            this.field = field;
            this.readTimeout = readTimeout;
            this.maxBytes = maxBytes;
            this.maxResponse = 4 * ((maxBytes + 2) / 3) + 256;
            this.unavailable = unavailable;
            this.inputError = inputError;
        }
    }

    private final String baseUrl;
    private final ObjectMapper json;

    ProductPreviewClient(@Value("${app.ai-engine.url:}") String baseUrl, ObjectMapper json) {
        this.baseUrl = baseUrl.strip();
        this.json = json;
    }

    byte[] request(Endpoint endpoint, Map<String, ?> body) {
        if (baseUrl.isBlank()) {
            throw new BusinessException(endpoint.unavailable);
        }
        try {
            return post(endpoint, json.writeValueAsBytes(body));
        } catch (IOException | IllegalArgumentException e) {
            // 파싱 예외에는 상품 데이터나 대사가 들어갈 수 있다.
            log.warn("미리보기 {} 실패: {}", endpoint, e.getClass().getSimpleName());
            throw new BusinessException(endpoint.unavailable);
        }
    }

    private byte[] post(Endpoint endpoint, byte[] request) throws IOException {
        URI uri = URI.create(baseUrl + (baseUrl.endsWith("/") ? "" : "/") + endpoint.path);
        if (!uri.isAbsolute()
                || !(uri.toURL().openConnection() instanceof HttpURLConnection connection)) {
            throw new BusinessException(endpoint.unavailable);
        }
        try {
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(endpoint.readTimeout);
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
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, endpoint.inputError);
            }
            if (status != 200 || connection.getContentLengthLong() > endpoint.maxResponse) {
                throw new BusinessException(endpoint.unavailable);
            }
            try (InputStream in = connection.getInputStream()) {
                return decode(endpoint, in.readNBytes(endpoint.maxResponse + 1));
            }
        } finally {
            connection.disconnect();
        }
    }

    private byte[] decode(Endpoint endpoint, byte[] data) throws IOException {
        if (data.length > endpoint.maxResponse) {
            throw new BusinessException(endpoint.unavailable);
        }
        JsonNode response =
                json.reader()
                        .with(
                                DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                                DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readTree(data);
        if (response == null || !response.path(endpoint.field).isTextual()) {
            throw new BusinessException(endpoint.unavailable);
        }
        byte[] bytes = Base64.getDecoder().decode(response.get(endpoint.field).textValue());
        if (bytes.length > endpoint.maxBytes) {
            throw new BusinessException(endpoint.unavailable);
        }
        return bytes;
    }
}
