package com.tcomuse.speech;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.auth.Role;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.support.Browser;
import com.tcomuse.support.Browser.Answer;
import com.tcomuse.support.Fixtures;
import com.tcomuse.support.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/** AI 엔진 대신 시험이 내부 주소를 부른다. */
@IntegrationTest
@TestPropertySource(properties = "app.speech.enabled=true")
@ExtendWith(OutputCaptureExtension.class)
class SpeechTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort private int port;
    @Autowired private Fixtures fixtures;
    @Autowired private JdbcClient jdbc;
    @Autowired private StringRedisTemplate redis;

    private static final String SETTINGS = "/api/admin/speech-settings";

    private Broadcast live;
    private Browser host;

    @BeforeEach
    void open() {
        live = fixtures.liveBroadcast(Instant.now());
        host = Browser.as(port, hostOf(live));
    }

    @Test
    @DisplayName("T-181 방송 중인 자기 방송의 진행자만 표를 받는다")
    void onlyHostGetsTicket() {
        String path = ticketPath(live);
        assertThat(Browser.visit(port).post(path).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).post(path).status())
                .isEqualTo(403);
        Browser otherHost = Browser.as(port, fixtures.member(Role.SHOWHOST));
        assertThat(otherHost.post(path).status()).isEqualTo(404);
        assertThat(host.post(path).status()).isEqualTo(200);

        Broadcast notYet =
                fixtures.scheduledBroadcast(
                        fixtures.member(Role.COMPANY), hostOf(live), Instant.now());
        assertThat(host.post(ticketPath(notYet)).errorCode()).isEqualTo("INVALID_STATE");
        end();
        assertThat(host.post(path).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("T-182 맞는 표로 온 글자만 받고, 표가 없거나 다르면 거절한다")
    void refusesWrongTicket(CapturedOutput output) throws Exception {
        String ticket = ticket();
        assertThat(check(ticket)).isEqualTo(200);

        for (String wrong :
                new String[] {
                    "", "없는 표", "1.", live.getId() + "." + UUID.randomUUID(), ticket + "0"
                }) {
            assertThat(check(wrong)).as(wrong).isIn(400, 401);
            assertThat(say(wrong, UUID.randomUUID(), "틀린 표로 보낸 말")).as(wrong).isIn(400, 401);
        }
        assertThat(received(output)).isZero();
    }

    @Test
    @DisplayName("T-182 새 표를 받으면 앞의 표를 쓸 수 없고, 방송이 끝나면 마지막 표도 쓸 수 없다")
    void refusesOldTicketAndEndedBroadcast(CapturedOutput output) throws Exception {
        String old = ticket();
        String ticket = ticket();
        assertThat(check(old)).isEqualTo(401);
        assertThat(say(old, UUID.randomUUID(), "옛 표로 보낸 말")).isEqualTo(401);

        end();
        assertThat(check(ticket)).isEqualTo(409);
        assertThat(say(ticket, UUID.randomUUID(), "끝난 뒤에 보낸 말")).isEqualTo(409);
        assertThat(received(output)).isZero();
    }

    @Test
    @DisplayName("T-225-10 듣는 창이 있는지는 마지막 표로 듣고 있다고 알린 동안만 참이고, 진행자만 본다")
    void knowsWhetherAnyoneListens() throws Exception {
        String path = "/api/broadcasts/" + live.getId() + "/speech-listening";
        assertThat(Browser.visit(port).get(path).status()).isEqualTo(401);
        assertThat(Browser.as(port, fixtures.member(Role.BUYER)).get(path).status()).isEqualTo(403);
        assertThat(Browser.as(port, fixtures.member(Role.SHOWHOST)).get(path).status())
                .isEqualTo(404);

        String old = ticket();
        assertThat(check(old)).isEqualTo(200);
        assertThat(listening(path)).as("표만 확인했다").isFalse();
        String ticket = ticket();
        assertThat(stillListening(old)).as("다른 창이 새 표를 받았다").isEqualTo(401);
        assertThat(listening(path)).isFalse();

        assertThat(stillListening(ticket)).isEqualTo(200);
        assertThat(listening(path)).isTrue();
        // 창이 닫히면 더 알리지 않으므로 저절로 거짓이 된다.
        assertThat(redis.getExpire("speech:listening:" + live.getId())).isBetween(1L, 10L);
        ticket();
        assertThat(listening(path)).as("새 표를 받고 아직 듣지 않는다").isFalse();
    }

    @Test
    @DisplayName("T-180 같은 줄이 두 번 와도 한 번만 받고, 글자 수만 로그에 남긴다")
    void receivesOnceAndLogsOnlyLength(CapturedOutput output) throws Exception {
        String ticket = ticket();
        UUID line = UUID.randomUUID();
        assertThat(say(ticket, line, "비밀스러운 말")).isEqualTo(200);
        assertThat(say(ticket, line, "비밀스러운 말")).isEqualTo(200);
        assertThat(say(ticket, UUID.randomUUID(), "다른 말")).isEqualTo(200);
        // 형식이 틀린 요청의 오류 글에도 남지 않아야 한다.
        assertThat(post("lines", Map.of("ticket", ticket, "text", "비밀스러운 말"))).isEqualTo(400);

        assertThat(received(output)).isEqualTo(2);
        assertThat(output).contains("broadcastId=" + live.getId() + ", 1줄, 7자");
        assertThat(output).doesNotContain("비밀스러운").doesNotContain(ticket);
        assertThat(soundOff()).isFalse();
    }

    /** 진짜 목록으로 소리가 꺼지는지까지 본다. 시험 방송에서 잘못 걸린 문장은 남기지 않아서 같은 꼴로 지었다. */
    @Test
    @DisplayName("T-176 헷갈리는 판매 말에는 소리가 이어지고, 붙어 적힌 욕설이면 꺼진다")
    void joinedSalesWordsKeepBroadcast() throws Exception {
        String ticket = ticket();
        for (String said :
                new String[] {
                    "보온병신상품 들어왔어요",
                    "꽃병신제품이에요",
                    "한병신청하실 분",
                    "두 병신상품 드려요",
                    "두 병신선하게 보내 드려요",
                    "지민 씨발볼이 넓으시죠",
                    "이 두 병신거예요",
                    "지민 씨발이라 편해 보여요",
                    "개새끼는 사료를 따로 먹여요",
                    "아, 씨 팔 때는 열 알씩 포장해요",
                    // 두 줄로 나뉘어 온 것
                    "아, 씨",
                    "팔 때는 열 알씩 포장해요",
                    "아, 씨 팔",
                    "때는 열 알씩 포장해요",
                    "이 옷 삼 호로새끼 고양이도 입어요",
                    "이 옷 삼, 호로새끼는 커요",
                    "텃밭에 심은 고추, 씨발아 잘 돼요",
                    "젓가락 열네 쌍년도 표시돼요",
                    // 세 줄로 나뉘어 온 것
                    "접시 두",
                    "쌍년도 각인 돼요",
                    "다음 상품이에요"
                }) {
            assertThat(say(ticket, UUID.randomUUID(), said)).isEqualTo(200);
            assertThat(soundOff()).as(said).isFalse();
        }

        UUID line = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            assertThat(say(ticket, line, "쌍년도 각인 돼요")).isEqualTo(200);
            assertThat(soundOff()).as("같은 줄이 다시 와도").isFalse();
        }

        assertThat(say(ticket, UUID.randomUUID(), "이런병신아")).isEqualTo(200);
        assertThat(soundOff()).isTrue();
    }

    @Test
    @DisplayName("T-176 앞줄을 보고 넘긴 말은 같은 줄이 다시 오거나 다음 줄이 와도 소리가 이어진다")
    void passedLineKeepsBroadcast() throws Exception {
        String ticket = ticket();
        for (String[] said :
                new String[][] {
                    {"이 옷 삼", "호로새끼는 커요"},
                    {"이 옷 삼.", "호로새끼는 커요"},
                    {"이 옷 3", "호로새끼는 커요"},
                    {"텃밭에 심은 고추", "씨발아 잘 돼요"},
                    {"텃밭에 심은 고추,", "씨발아 잘 돼요"}
                }) {
            UUID resent = UUID.randomUUID();
            assertKeeps(ticket, UUID.randomUUID(), said[0]);
            assertKeeps(ticket, resent, said[1]);
            assertKeeps(ticket, resent, said[1]);
            assertKeeps(ticket, resent, said[1]);

            assertKeeps(ticket, UUID.randomUUID(), said[0]);
            assertKeeps(ticket, UUID.randomUUID(), said[1]);
            assertKeeps(ticket, UUID.randomUUID(), "다음 상품입니다");
        }

        // 새로 이은 연결에서는 앞 연결의 줄을 앞말로 보지 않는다.
        assertKeeps(ticket, UUID.randomUUID(), "이 옷 삼");
        assertThat(say(ticket(), UUID.randomUUID(), "호로새끼")).isEqualTo(200);
        assertThat(soundOff()).isTrue();
    }

    @Test
    @DisplayName("T-386-1 운영자만 감지 설정을 읽고 바꾼다")
    void adminOnly() {
        assertThat(Browser.visit(port).get(SETTINGS).status()).isEqualTo(401);
        for (Role role : new Role[] {Role.SHOWHOST, Role.COMPANY, Role.BUYER}) {
            Browser other = Browser.as(port, fixtures.member(role));
            assertThat(other.get(SETTINGS).status()).isEqualTo(403);
            assertThat(other.post(SETTINGS, Map.of("enabled", false)).status()).isEqualTo(403);
        }
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        assertThat(admin.post(SETTINGS, Map.of()).status()).isEqualTo(400);
        assertThat(admin.get(SETTINGS).data().required("enabled").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("T-386-2 운영자가 끄면 모든 방송의 새 표와 기존 연결을 막고 켜면 새 표로만 듣는다")
    void switchesAllBroadcasts() throws Exception {
        Browser admin = Browser.as(port, fixtures.member(Role.ADMIN));
        Broadcast other = fixtures.liveBroadcast(Instant.now());
        Browser second = Browser.as(port, hostOf(other));
        String firstTicket = ticket();
        String otherTicket = second.post(ticketPath(other)).data().required("ticket").asText();
        String path = "/api/broadcasts/" + live.getId();
        String listening = path + "/speech-listening";
        assertThat(stillListening(firstTicket)).isEqualTo(200);
        assertThat(admin.post(SETTINGS, Map.of("enabled", true)).status()).isEqualTo(200);
        assertThat(check(firstTicket)).isEqualTo(200);
        try {
            assertThat(admin.post(SETTINGS, Map.of("enabled", false)).status()).isEqualTo(200);
            assertThat(admin.get(SETTINGS).data().required("enabled").asBoolean()).isFalse();
            assertThat(
                            jdbc.sql("SELECT enabled FROM speech_settings")
                                    .query(Boolean.class)
                                    .single())
                    .isFalse();
            assertThat(host.get(path).data().required("speechToText").asBoolean()).isFalse();
            assertThat(host.get(listening).data().required("speechToText").asBoolean()).isFalse();
            assertThat(listening(listening)).isFalse();
            assertThat(stillListening(firstTicket)).isEqualTo(409);
            assertThat(say(otherTicket, UUID.randomUUID(), "꺼진 동안")).isEqualTo(409);
            assertThat(host.post(ticketPath(live)).data().isNull()).isTrue();
            assertThat(second.post(ticketPath(other)).data().isNull()).isTrue();
        } finally {
            assertThat(admin.post(SETTINGS, Map.of("enabled", true)).status()).isEqualTo(200);
        }
        assertThat(check(firstTicket)).isEqualTo(409);
        assertThat(host.get(listening).data().required("speechToText").asBoolean()).isTrue();
        assertThat(check(ticket())).isEqualTo(200);
    }

    private void assertKeeps(String ticket, UUID lineId, String said) throws Exception {
        assertThat(say(ticket, lineId, said)).as(said).isEqualTo(200);
        assertThat(soundOff()).as(said).isFalse();
    }

    private boolean soundOff() {
        return host.get("/api/broadcasts/" + live.getId()).data().at("/sound/off").asBoolean();
    }

    private String ticket() {
        Answer answer = host.post(ticketPath(live));
        assertThat(answer.status()).isEqualTo(200);
        return answer.data().path("ticket").asText();
    }

    private int check(String ticket) throws Exception {
        return post("check", Map.of("ticket", ticket));
    }

    private int stillListening(String ticket) throws Exception {
        return post("check", Map.of("ticket", ticket, "listening", true));
    }

    private boolean listening(String path) {
        return host.get(path).data().path("listening").asBoolean();
    }

    private int say(String ticket, UUID lineId, String text) throws Exception {
        return post(
                "lines",
                Map.of(
                        "ticket",
                        ticket,
                        "lineId",
                        lineId.toString(),
                        "spokenAt",
                        Instant.now().toString(),
                        "text",
                        text));
    }

    /** AI 엔진은 브라우저가 아니라서 쿠키도 CSRF 토큰도 보내지 않는다. */
    private int post(String path, Map<String, ?> body) throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/internal/speech/" + path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                        .build();
        return HTTP.send(request, BodyHandlers.discarding()).statusCode();
    }

    private void end() {
        assertThat(host.post("/api/broadcasts/" + live.getId() + "/end").status()).isEqualTo(200);
    }

    private static String ticketPath(Broadcast broadcast) {
        return "/api/broadcasts/" + broadcast.getId() + "/speech-ticket";
    }

    private static int received(CapturedOutput output) {
        return output.getAll().split("말을 글자로 받음", -1).length - 1;
    }

    private long hostOf(Broadcast broadcast) {
        return jdbc.sql("SELECT host_id FROM broadcasts WHERE id = :id")
                .param("id", broadcast.getId())
                .query(Long.class)
                .single();
    }
}
