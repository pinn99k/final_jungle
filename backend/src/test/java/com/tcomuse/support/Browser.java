package com.tcomuse.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 브라우저 창 하나. 쿠키를 저장했다가 다음 요청에 보내고, 바꾸는 요청에는 CSRF 번호를 함께 보낸다. */
public final class Browser {

    public static final String PASSWORD = "only-for-this-test";
    public static final String HOST = "showhost@tcomuse.test";
    public static final String BUYER = "buyer@tcomuse.test";
    public static final String COMPANY = "company@tcomuse.test";
    public static final String ADMIN = "admin@tcomuse.test";

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 상태 번호와 봉투. {@code data}와 {@code error}를 바로 꺼내 쓴다. */
    public record Answer(int status, JsonNode body) {

        public JsonNode data() {
            return body.path("data");
        }

        public String errorCode() {
            return body.at("/error/code").asText();
        }
    }

    private final int port;
    private final Map<String, String> cookies = new ConcurrentHashMap<>();
    private Long memberId;

    private Browser(int port) {
        this.port = port;
        assertThat(get("/api/health").status()).isEqualTo(200);
    }

    /** 로그인하지 않고 들어온 사람. */
    public static Browser visit(int port) {
        return new Browser(port);
    }

    public static Browser login(int port, String email) {
        Browser browser = visit(port);
        Answer answer =
                browser.send(
                        browser.request("/api/auth/login")
                                .header("Content-Type", "application/x-www-form-urlencoded")
                                .POST(
                                        HttpRequest.BodyPublishers.ofString(
                                                "email="
                                                        + encode(email)
                                                        + "&password="
                                                        + PASSWORD)));
        assertThat(answer.status()).as("로그인 %s", email).isEqualTo(200);
        browser.memberId = answer.data().path("id").asLong();
        return browser;
    }

    public Answer get(String path) {
        return send(request(path).GET());
    }

    public Answer post(String path) {
        return send(request(path).POST(HttpRequest.BodyPublishers.noBody()));
    }

    public Answer post(String path, Object body) {
        return send(jsonPost(path, body));
    }

    public Answer order(UUID requestId, Object body) {
        return send(jsonPost("/api/orders", body).header("Idempotency-Key", requestId.toString()));
    }

    public LiveSocket connect() {
        return LiveSocket.open(this);
    }

    public long memberId() {
        return memberId;
    }

    int port() {
        return port;
    }

    public String csrf() {
        return cookies.get("XSRF-TOKEN");
    }

    String cookieHeader() {
        return cookies.entrySet().stream()
                .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                .collect(Collectors.joining("; "));
    }

    private HttpRequest.Builder jsonPost(String path, Object body) {
        try {
            return request(path)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpRequest.Builder request(String path) {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookieHeader());
        }
        if (csrf() != null) {
            request.header("X-XSRF-TOKEN", csrf());
        }
        return request;
    }

    private Answer send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = HTTP.send(request.build(), BodyHandlers.ofString());
            response.headers()
                    .allValues("Set-Cookie")
                    .forEach(line ->
                            HttpCookie.parse(line)
                                    .forEach(c -> cookies.put(c.getName(), c.getValue())));
            return new Answer(response.statusCode(), JSON.readTree(response.body()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
