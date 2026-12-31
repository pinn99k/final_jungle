package com.tcomuse.broadcast;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class TimelineAnalyzer {
    record Input(
            UUID keyId,
            List<String> products,
            int current,
            boolean automatic,
            List<String> topics,
            List<String> lines) {
        @Override
        public String toString() {
            return "Input[비공개]";
        }
    }

    record Hit(int line, int product, int topic) {}

    record Result(List<Hit> marks, int target, int line, int inputTokens, int outputTokens) {
        void validate(Input input) {
            if (inputTokens < 0
                    || inputTokens > 8192
                    || outputTokens < 0
                    || outputTokens > 384
                    || marks == null
                    || marks.size() > 160
                    || target < 0
                    || target > input.products().size()
                    || (target == 0 && line != 0)
                    || (target != 0
                            && (!input.automatic()
                                    || target == input.current()
                                    || line < 1
                                    || line > input.lines().size())))
                throw new IllegalArgumentException();
            for (var hit : marks) {
                int expected = target != 0 && hit.line() >= line ? target : input.current();
                if (hit.line() < 1
                        || hit.line() > input.lines().size()
                        || expected == 0
                        || hit.product() != expected
                        || hit.topic() < 1
                        || hit.topic() > input.topics().size())
                    throw new IllegalArgumentException();
            }
        }
    }

    private final HttpClient client =
            HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(2))
                    .build();
    private final String url;
    private final String token;
    private final ObjectMapper mapper;

    TimelineAnalyzer(
            @Value("${app.ai-engine.url}") String url,
            @Value("${app.timeline.token:}") String token,
            ObjectMapper mapper) {
        this.url = url.strip().replaceAll("/+$", "");
        this.token = token;
        this.mapper = mapper;
    }

    boolean ready() {
        return (url.startsWith("http://") || url.startsWith("https://"))
                && token.matches("[!-~]{32,}");
    }

    Result analyze(Input input) throws Exception {
        if (!ready()) throw new IllegalStateException();
        HttpRequest request =
                HttpRequest.newBuilder(URI.create(url + "/internal/timeline"))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + token)
                        .timeout(Duration.ofSeconds(12))
                        .POST(
                                HttpRequest.BodyPublishers.ofByteArray(
                                        mapper.writeValueAsBytes(input)))
                        .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > 65536)
            throw new IllegalStateException();
        return mapper.readerFor(Result.class)
                .with(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .readValue(response.body());
    }
}
