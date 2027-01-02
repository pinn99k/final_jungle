package com.tcomuse.product;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.product.ProductQaService.Evidence;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class ProductQaClient {
    record Selection(List<Integer> rows, int inputTokens, int outputTokens) {}

    private static final Duration TIMEOUT = Duration.ofMillis(4500);
    private static final int MAX_BYTES = 1024;
    private final HttpClient http =
            HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(1))
                    .build();
    private final String url;
    private final String token;
    private final String mode;
    private final ObjectMapper json;

    ProductQaClient(
            @Value("${app.ai-engine.url}") String url,
            @Value("${app.product-qa.token:}") String token,
            @Value("${app.product-qa.mode:off}") String mode,
            ObjectMapper json) {
        this.url = url.strip().replaceAll("/+$", "");
        this.token = token;
        this.mode = mode;
        this.json = json;
    }

    boolean enabled() {
        return (mode.equals("mock") || mode.equals("bedrock"))
                && token.matches("[!-~]{32,}")
                && (url.startsWith("http://") || url.startsWith("https://"));
    }

    Selection select(String question, List<Evidence> candidates)
            throws IOException, InterruptedException {
        if (!enabled()) throw new IllegalArgumentException();
        // 원래 상품 항목은 그대로 두고 문답 때문에 모델 입력 한도를 넘지 않게 한다.
        List<Evidence> facts = new ArrayList<>();
        int remaining = 29000 - json.writeValueAsBytes(question).length;
        for (var row : candidates) {
            remaining -= json.writeValueAsBytes(row).length + 1;
            if (row.qa() != null && remaining < 0) break;
            facts.add(row);
        }
        var body = json.writeValueAsBytes(Map.of("question", question, "facts", facts));
        var request =
                HttpRequest.newBuilder(URI.create(url + "/internal/product-qa"))
                        .header("Authorization", "Bearer " + token)
                        .header("X-Product-QA-Mode", mode)
                        .header("Content-Type", "application/json")
                        .timeout(TIMEOUT)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build();
        byte[] response = receive(request);
        JsonNode answer =
                json.reader()
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readTree(response);
        if (answer == null
                || !answer.isObject()
                || answer.size() != 3
                || !answer.path("rows").isArray()
                || answer.path("rows").size() > 3) throw new IOException();
        List<Integer> rows = new ArrayList<>();
        for (var item : answer.path("rows")) {
            if (!item.isInt()
                    || item.intValue() < 1
                    || item.intValue() > facts.size()
                    || rows.contains(item.intValue())) throw new IOException();
            rows.add(item.intValue());
        }
        int in = usage(answer, "inputTokens", ProductQaBudget.MAX_INPUT);
        int out = usage(answer, "outputTokens", ProductQaBudget.MAX_OUTPUT);
        return new Selection(rows, in, out);
    }

    private byte[] receive(HttpRequest request) throws IOException, InterruptedException {
        // Java 21의 요청 시간 제한은 헤더에서 끝난다. 본문을 다 받을 때까지 별도로 제한한다.
        var bytes = new ByteArrayOutputStream();
        var handler =
                HttpResponse.BodyHandlers.ofByteArrayConsumer(part ->
                        part.ifPresent(chunk -> {
                            if (chunk.length > MAX_BYTES - bytes.size())
                                throw new IllegalArgumentException();
                            bytes.writeBytes(chunk);
                        }));
        var pending = http.sendAsync(request, handler);
        try {
            var response = pending.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() != 200) throw new IOException();
            return bytes.toByteArray();
        } catch (ExecutionException | TimeoutException | CancellationException ex) {
            throw new IOException(ex);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    private int usage(JsonNode answer, String field, int max) throws IOException {
        var value = answer.path(field);
        if (!value.isInt()
                || (mode.equals("mock")
                        ? value.intValue() != 0
                        : value.intValue() < 1 || value.intValue() > max)) throw new IOException();
        return value.intValue();
    }
}
