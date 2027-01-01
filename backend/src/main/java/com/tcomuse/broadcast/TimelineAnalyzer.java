package com.tcomuse.broadcast;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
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
            List<String> lines,
            List<Detail> details,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> context,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> background,
            List<Integer> assigned) {
        @Override
        public String toString() {
            return "Input[비공개]";
        }
    }

    record Detail(int price, String material, List<String> colors, List<String> sizes) {
        static Detail from(BroadcastProduct product) {
            String material = TimelineCaptions.masked(product.material());
            return new Detail(
                    product.price(),
                    material != null && material.length() <= 64 ? material : null,
                    options(product, BroadcastProduct.Option::color),
                    options(product, BroadcastProduct.Option::size));
        }

        // 최대 50개 상품과 자막을 넣어도 내부 요청의 크기 제한을 넘지 않게 한다.
        private static List<String> options(
                BroadcastProduct product, Function<BroadcastProduct.Option, String> value) {
            return product.options().stream()
                    .map(value)
                    .filter(Objects::nonNull)
                    .filter(v -> v.length() <= 12)
                    .map(TimelineCaptions::masked)
                    .filter(Objects::nonNull)
                    .distinct()
                    .limit(5)
                    .toList();
        }

        @Override
        public String toString() {
            return "Detail[비공개]";
        }
    }

    record Hit(
            @JsonProperty(required = true) int line,
            @JsonProperty(required = true) int product,
            @JsonProperty(required = true) int topic) {}

    /** 상품 0은 명시적인 설명 종료다. 전환은 앞 상품의 종료를 포함한다. */
    record Change(
            @JsonProperty(required = true) int line, @JsonProperty(required = true) int product) {}

    record Result(
            @JsonProperty(required = true) List<Hit> marks,
            @JsonProperty(required = true) int target,
            @JsonProperty(required = true) int line,
            @JsonProperty(required = true) int inputTokens,
            @JsonProperty(required = true) int outputTokens,
            List<Change> changes) {
        Result(List<Hit> marks, int target, int line, int inputTokens, int outputTokens) {
            this(marks, target, line, inputTokens, outputTokens, null);
        }

        Result {
            // 이전 엔진은 한 구간에 소개 시작을 최대 한 번만 보낸다.
            if (changes == null)
                changes = target == 0 ? List.of() : List.of(new Change(line, target));
        }

        void validate(Input input) {
            // 구버전 응답과 잘못된 모델 응답 모두에서 전환, 종료, 다른 상품으로의 기록을 거부한다.
            if (input.automatic()
                    || target != 0
                    || line != 0
                    || !changes.isEmpty()
                    || inputTokens < 0
                    || inputTokens > 8192
                    || outputTokens < 0
                    || outputTokens > 384
                    || marks == null
                    || marks.size() > 160
                    || input.assigned().size() != input.lines().size())
                throw new IllegalArgumentException();
            for (var hit : marks) {
                if (hit == null
                        || hit.line() < 1
                        || hit.line() > input.lines().size()
                        || hit.product() < 1
                        || hit.product() > input.products().size()
                        || hit.product() != input.assigned().get(hit.line() - 1)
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
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .readValue(response.body());
    }
}
