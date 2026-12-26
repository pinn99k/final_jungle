package com.tcomuse.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;

/** 브라우저 창 하나. 로그인을 만들면 {@link #as}의 안쪽만 진짜 로그인으로 바꾼다. */
public final class Browser {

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
    private final String cookie;

    private Browser(int port, String cookie) {
        this.port = port;
        this.cookie = cookie;
    }

    /** 로그인하지 않고 들어온 사람. */
    public static Browser visit(int port) {
        return new Browser(port, "");
    }

    /** 이 회원으로 들어온 사람. 회원은 {@link Fixtures#member}로 만든다. */
    public static Browser as(int port, long memberId) {
        return withCookie(port, "DEV_MEMBER=" + memberId);
    }

    public static Browser withCookie(int port, String cookie) {
        return new Browser(port, cookie);
    }

    public Answer get(String path) {
        return send(request(path).GET());
    }

    public Answer post(String path, Object body) {
        try {
            return send(
                    request(path)
                            .header("Content-Type", "application/json")
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            JSON.writeValueAsString(body))));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public LiveSocket connect() {
        return LiveSocket.open(this);
    }

    int port() {
        return port;
    }

    String cookie() {
        return cookie;
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Cookie", cookie);
    }

    private static Answer send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = HTTP.send(request.build(), BodyHandlers.ofString());
            return new Answer(response.statusCode(), JSON.readTree(response.body()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
