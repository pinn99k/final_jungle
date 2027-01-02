package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PresenterVoiceTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    @DisplayName("T-318-2 대사 한 줄만 보내고 PCM WAV를 같은 바이트로 돌려준다")
    void preview() throws Exception {
        var status = new AtomicInteger(200);
        var request = new AtomicReference<byte[]>();
        var reply = new AtomicReference<>(JSON.writeValueAsBytes(Map.of("audio", wav(18))));
        var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext(
                "/presenter-voice",
                exchange -> {
                    request.set(exchange.getRequestBody().readAllBytes());
                    byte[] body = reply.get();
                    exchange.sendResponseHeaders(status.get(), 0);
                    try (var out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                });
        server.start();
        try {
            var voice =
                    new PresenterVoice(
                            new ProductPreviewClient(
                                    "http://localhost:" + server.getAddress().getPort(), JSON));
            String sentence = "가".repeat(79) + "🛋";
            var result = voice.generate(line("  " + sentence + "  "));
            assertThat(JSON.readTree(request.get()))
                    .isEqualTo(JSON.valueToTree(Map.of("text", sentence)));
            assertThat(result.audio()).isEqualTo(wav(18));
            assertThat(JSON.readTree(JSON.writeValueAsBytes(result)).path("audio").binaryValue())
                    .isEqualTo(wav(18));
            for (Object bad :
                    List.of("!", new byte[] {1, 2}, new byte[PresenterVoice.MAX_BYTES + 1])) {
                reply.set(JSON.writeValueAsBytes(Map.of("audio", bad)));
                fails(voice, ErrorCode.VOICE_UNAVAILABLE);
            }
            reply.set(JSON.writeValueAsBytes(Map.of("model", wav(16))));
            fails(voice, ErrorCode.VOICE_UNAVAILABLE);
            reply.set(new byte[0]);
            status.set(422);
            fails(voice, ErrorCode.VALIDATION_ERROR);
            status.set(503);
            fails(voice, ErrorCode.VOICE_UNAVAILABLE);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("T-318-2 주소가 비었으면 음성을 요청하지 않고 잘못된 입력과 구분한다")
    void unconfigured() {
        var voice = new PresenterVoice(new ProductPreviewClient("", JSON));
        fails(voice, ErrorCode.VOICE_UNAVAILABLE);
        for (String invalid : List.of("", " ", "가".repeat(81), "두\n줄", "탭\t문자", "숨김\u200b문자")) {
            assertThatThrownBy(() -> voice.generate(line(invalid)))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        }
    }

    @Test
    @DisplayName("T-318-2 WAV 크기, 음성 형식, 채널, 표본 수와 데이터 길이를 확인한다")
    void invalidAudio() {
        for (int fmt : List.of(16, 18)) {
            byte[] valid = wav(fmt);
            assertThat(PresenterVoice.validWav(valid)).isTrue();
            for (int offset :
                    List.of(0, 4, 8, 12, 16, 20, 22, 24, 28, 32, 34, 20 + fmt, 24 + fmt)) {
                byte[] bad = valid.clone();
                bad[offset] ^= 1;
                assertThat(PresenterVoice.validWav(bad)).as("WAV 위치 %s", offset).isFalse();
            }
        }
        assertThat(PresenterVoice.validWav(new byte[45])).isFalse();
        assertThat(PresenterVoice.validWav(new byte[PresenterVoice.MAX_BYTES + 1])).isFalse();
    }

    private static PresenterVoice.Line line(String text) {
        return new PresenterVoice.Line(JSON.valueToTree(text));
    }

    private static void fails(PresenterVoice voice, ErrorCode code) {
        assertThatThrownBy(() -> voice.generate(line("안녕하세요.")))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private static byte[] wav(int fmt) {
        int length = 28 + fmt + 4;
        ByteBuffer data = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46464952)
                .putInt(length - 8)
                .putInt(0x45564157)
                .putInt(0x20746d66)
                .putInt(fmt);
        data.putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000);
        data.putShort((short) 2).putShort((short) 16);
        if (fmt == 18) data.putShort((short) 0);
        return data.putInt(0x61746164).putInt(4).putInt(123).array();
    }
}
