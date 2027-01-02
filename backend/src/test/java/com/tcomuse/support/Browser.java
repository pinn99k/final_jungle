package com.tcomuse.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 브라우저 창 하나. 쿠키를 저장했다가 다음 요청에 보내고, 바꾸는 요청에는 CSRF 토큰을 함께 보낸다. */
public final class Browser {

    /** {@link Fixtures#member}로 만든 회원의 비밀번호. */
    static final String PASSWORD = "only-for-this-test";

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 상태 번호와 봉투. {@code data}와 {@code error}를 바로 꺼내 쓴다. 봉투가 아닌 답이면 {@code body}가 비어 있다. */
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

    private final String forwardedFor;

    private volatile Map<String, Object> delivery;

    private Browser(int port, String forwardedFor) {
        this.port = port;
        this.forwardedFor = forwardedFor;
        // CSRF 토큰은 첫 답의 쿠키로 온다.
        assertThat(get("/api/health").status()).isEqualTo(200);
    }

    /** 로그인하지 않고 들어온 사람. */
    public static Browser visit(int port) {
        return new Browser(port, null);
    }

    /** 다른 곳에서 들어온 사람. 배포한 서버에서 로드밸런서가 붙이는 {@code X-Forwarded-For}를 그대로 적는다. */
    public static Browser visitFrom(int port, String forwardedFor) {
        return new Browser(port, forwardedFor);
    }

    /** 이 회원으로 로그인한 사람. 회원은 {@link Fixtures#member}로 만든다. */
    public static Browser as(int port, long memberId) {
        return login(port, Fixtures.emailOf(memberId), PASSWORD);
    }

    public static Browser login(int port, String email, String password) {
        Browser browser = visit(port);
        assertThat(browser.tryLogin(email, password).status()).as("로그인 %s", email).isEqualTo(200);
        return browser;
    }

    /** 실패할 수도 있는 로그인. */
    public Answer tryLogin(String email, String password) {
        return send(
                request("/api/auth/login")
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(
                                HttpRequest.BodyPublishers.ofString(
                                        "email="
                                                + encode(email)
                                                + "&password="
                                                + encode(password))));
    }

    public static Browser withCookie(int port, String name, String value) {
        Browser browser = visit(port);
        browser.cookies.put(name, value);
        return browser;
    }

    public Answer get(String path) {
        return send(request(path).GET());
    }

    public HttpResponse<byte[]> getEncoded(String path, String acceptEncoding)
            throws IOException, InterruptedException {
        return HTTP.send(
                request(path).header("Accept-Encoding", acceptEncoding).GET().build(),
                BodyHandlers.ofByteArray());
    }

    public Answer post(String path) {
        return send(request(path).POST(HttpRequest.BodyPublishers.noBody()));
    }

    public Answer put(String path) {
        return send(request(path).PUT(HttpRequest.BodyPublishers.noBody()));
    }

    public Answer put(String path, Object body) {
        return put(request(path), body);
    }

    /** 쿠키는 지금의 것이고 토큰만 전에 받은 것이다. 다른 탭에서 로그인한 사람이 바뀐 직후에 옛 탭이 보내는 요청과 같다. */
    public Answer putWithOldCsrf(String path, Object body, String token) {
        return put(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Cookie", cookieHeader())
                        .header("X-XSRF-TOKEN", token),
                body);
    }

    private Answer put(HttpRequest.Builder request, Object body) {
        try {
            return send(
                    request.header("Content-Type", "application/json")
                            .PUT(
                                    HttpRequest.BodyPublishers.ofString(
                                            JSON.writeValueAsString(body))));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public Answer deleteWithoutCsrf(String path) {
        return send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Cookie", cookieHeader())
                        .DELETE());
    }

    public Answer delete(String path) {
        return send(request(path).DELETE());
    }

    public Answer postBytes(String path, byte[] body) {
        return send(
                request(path)
                        .header("Content-Type", "application/octet-stream")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body)));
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

    /** 요청 번호를 붙여 사고 결제까지 마친다. 같은 번호로 다시 부르면 다시 보낸 요청이다. 결제가 끝난 주문을 준다. */
    public Answer order(UUID requestId, Object body) {
        Answer placed = untilKnown(() -> place(requestId, body));
        if (placed.status() != 201 || placed.data().path("payment").isNull()) {
            return placed;
        }
        Answer paid =
                untilKnown(() ->
                        pay(placed, FakeToss.authenticate(paymentId(placed), amount(placed))));
        return paid.status() == 200 ? new Answer(placed.status(), paid.body()) : paid;
    }

    /** 주문하기까지만 누른다. 답의 {@code payment}로 토스 창을 연다. */
    public Answer place(UUID requestId, Object body) {
        return post(requestId, "/api/orders", withDelivery(body));
    }

    /** 받는 곳을 적지 않은 주문에는 이 사람의 배송지를 붙인다. 받는 곳 없이 보내려면 {@link #post}를 쓴다. */
    private Object withDelivery(Object body) {
        if (!(body instanceof Map<?, ?> order) || order.containsKey("delivery")) {
            return body;
        }
        Map<String, Object> mine = delivery();
        if (mine == null) {
            return body;
        }
        Map<Object, Object> filled = new HashMap<>(order);
        filled.put("delivery", mine);
        return filled;
    }

    /**
     * 주문에 적는 받는 곳. 처음 부를 때 가짜 배송지를 저장한다. 같은 내용은 하나만 생겨, 같은 회원의 다른 창도 같은 것을 받는다. 저장할 수 없는 사람(로그인하지
     * 않았거나 소비자가 아님)이면 {@code null}.
     */
    public Map<String, Object> delivery() {
        if (delivery == null) {
            Answer saved = post("/api/addresses", fakeAddress("시험 받는 곳"));
            if (saved.status() != 201) {
                return null;
            }
            delivery = deliveryOf(saved);
        }
        return delivery;
    }

    /** 저장한 답을 주문 본문의 {@code delivery}로. */
    public static Map<String, Object> deliveryOf(Answer saved) {
        return Map.of(
                "addressId",
                saved.data().path("id").asLong(),
                "version",
                saved.data().path("version").asInt());
    }

    /** 실제로 있지 않은 주소. 받는 사람만 다르면 다른 배송지다. */
    public static Map<String, Object> fakeAddress(String recipient) {
        return Map.of(
                "recipient",
                recipient,
                "phone",
                "01000000000",
                "zonecode",
                "00000",
                "address",
                "시험시 가짜로 1",
                "detail",
                "101호");
    }

    /** 토스 창에서 받은 결제 번호로 승인을 부탁한다. */
    public Answer pay(Answer placed, String paymentKey) {
        return post(
                "/api/payments/" + paymentId(placed) + "/confirm",
                Map.of("paymentKey", paymentKey, "amount", amount(placed)));
    }

    /** 결제하지 않고 토스 창을 닫는다. */
    public Answer abandon(Answer placed) {
        return post("/api/payments/" + paymentId(placed) + "/abandon");
    }

    /** 토스에 보내는 주문 번호. */
    public static String paymentId(Answer placed) {
        return placed.data().at("/payment/id").asText();
    }

    private static int amount(Answer placed) {
        return placed.data().path("totalAmount").asInt();
    }

    /** 다른 창이 먼저 보낸 결제의 답을 기다린다. 화면도 이렇게 한다. */
    private static Answer untilKnown(Supplier<Answer> ask) {
        Answer answer = ask.get();
        for (int i = 0; i < 100 && answer.errorCode().equals("PAYMENT_CONFIRMING"); i++) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            answer = ask.get();
        }
        return answer;
    }

    /** 산 것을 남은 만큼 모두 취소한다. */
    public Answer cancelAll(long orderId) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (JsonNode item : get("/api/orders/" + orderId).data().path("items")) {
            int left = item.path("quantity").asInt() - item.path("canceledQuantity").asInt();
            items.add(Map.of("orderItemId", item.path("id").asLong(), "quantity", left));
        }
        return post(
                UUID.randomUUID(),
                "/api/orders/" + orderId + "/cancel",
                Map.of("items", items.reversed()));
    }

    /** 요청 번호를 붙여 보낸다. */
    public Answer post(UUID requestId, String path, Object body) {
        try {
            return send(
                    request(path)
                            .header("Content-Type", "application/json")
                            .header("Idempotency-Key", requestId.toString())
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            JSON.writeValueAsString(body))));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 요청 번호를 붙여 바꾼다. */
    public Answer patch(UUID requestId, String path, Object body) {
        try {
            return send(
                    request(path)
                            .header("Content-Type", "application/json")
                            .header("Idempotency-Key", requestId.toString())
                            .method(
                                    "PATCH",
                                    HttpRequest.BodyPublishers.ofString(
                                            JSON.writeValueAsString(body))));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 상품 올리기처럼 요청 번호를 붙여, JSON 한 칸과 이름이 같은 파일 여럿을 함께 보낸다. */
    public Answer postWithFiles(
            UUID requestId,
            String path,
            String jsonName,
            Object json,
            String fileName,
            List<byte[]> files) {
        return postWithFiles(requestId, path, jsonName, json, fileName, files, null);
    }

    public Answer postWithFiles(
            UUID requestId,
            String path,
            String jsonName,
            Object json,
            String fileName,
            List<byte[]> files,
            byte[] model) {
        return files("POST", requestId, path, jsonName, json, fileName, files, model);
    }

    public Answer putModel(String path, byte[] model) {
        return files("PUT", null, path, null, null, null, List.of(), model);
    }

    private Answer files(
            String method,
            UUID requestId,
            String path,
            String jsonName,
            Object json,
            String fileName,
            List<byte[]> files,
            byte[] model) {
        String boundary = "----tcomuse-test";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try {
            if (jsonName != null) {
                part(body, boundary, jsonName, "", "application/json");
                body.write(JSON.writeValueAsBytes(json));
            }
            for (byte[] file : files) {
                part(body, boundary, fileName, "; filename=\"photo\"", "image/jpeg");
                body.write(file);
            }
            if (model != null) {
                part(body, boundary, "model", "; filename=\"product.glb\"", "model/gltf-binary");
                body.write(model);
            }
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        var upload =
                request(path).header("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (requestId != null) upload.header("Idempotency-Key", requestId.toString());
        return send(
                upload.method(method, HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())));
    }

    private static void part(
            ByteArrayOutputStream body, String boundary, String name, String extra, String type)
            throws IOException {
        body.write(
                ("\r\n--%s\r\nContent-Disposition: form-data; name=\"%s\"%s\r\nContent-Type: %s\r\n\r\n")
                        .formatted(boundary, name, extra, type)
                        .getBytes(StandardCharsets.UTF_8));
    }

    public LiveSocket connect() {
        return LiveSocket.open(this);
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

    private HttpRequest.Builder request(String path) {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookieHeader());
        }
        if (forwardedFor != null) {
            request.header("X-Forwarded-For", forwardedFor);
        }
        if (csrf() != null) {
            request.header("X-XSRF-TOKEN", csrf());
        }
        return request;
    }

    public HttpResponse<String> getHtml(String path) {
        return sendRaw(request(path).GET().header("Accept", "text/html"));
    }

    public HttpResponse<String> head(String path) {
        return sendRaw(request(path).method("HEAD", HttpRequest.BodyPublishers.noBody()));
    }

    private Answer send(HttpRequest.Builder request) {
        HttpResponse<String> response = sendRaw(request);
        return new Answer(response.statusCode(), parse(response.body()));
    }

    private HttpResponse<String> sendRaw(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = HTTP.send(request.build(), BodyHandlers.ofString());
            response.headers()
                    .allValues("Set-Cookie")
                    .forEach(line -> HttpCookie.parse(line).forEach(this::remember));
            return response;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void remember(HttpCookie cookie) {
        // Max-Age=0은 지우라는 뜻이다. 빈 값으로 남기면 진짜 브라우저와 달리 빈 쿠키를 계속 보낸다.
        if (cookie.getMaxAge() == 0) {
            cookies.remove(cookie.getName());
        } else {
            cookies.put(cookie.getName(), cookie.getValue());
        }
    }

    private static JsonNode parse(String body) {
        try {
            return JSON.readTree(body);
        } catch (JsonProcessingException e) {
            return MissingNode.getInstance();
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
