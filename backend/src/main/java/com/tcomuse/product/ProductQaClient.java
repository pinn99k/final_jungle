package com.tcomuse.product;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.product.ProductFacts.Fact;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class ProductQaClient {
    record Selection(List<Integer> rows, int inputTokens, int outputTokens) {}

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

    Selection select(String question, List<Fact> facts) throws IOException, InterruptedException {
        if (!enabled()) throw new IllegalArgumentException();
        var body = json.writeValueAsBytes(Map.of("question", question, "facts", facts));
        var request =
                HttpRequest.newBuilder(URI.create(url + "/internal/product-qa"))
                        .header("Authorization", "Bearer " + token)
                        .header("X-Product-QA-Mode", mode)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofMillis(4500))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > 1024) throw new IOException();
        JsonNode answer =
                json.reader()
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readTree(response.body());
        if (!answer.isObject()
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

    private int usage(JsonNode answer, String field, int max) throws IOException {
        var value = answer.path(field);
        if (!value.isInt()
                || (mode.equals("mock")
                        ? value.intValue() != 0
                        : value.intValue() < 1 || value.intValue() > max)) throw new IOException();
        return value.intValue();
    }
}
