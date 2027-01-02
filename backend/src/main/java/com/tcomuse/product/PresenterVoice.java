package com.tcomuse.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** 진행자 음성을 한 줄씩 들려준다. 대사와 파일은 저장하지 않는다. */
@Service
class PresenterVoice {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    // FastAPI의 str.isprintable()과 같이 공백 한 칸을 제외한 구분자와 제어 문자를 거른다.
    private static final Pattern NON_PRINTABLE = Pattern.compile("[\\p{C}\\p{Z}&&[^ ]]");

    private final ProductPreviewClient client;

    PresenterVoice(ProductPreviewClient client) {
        this.client = client;
    }

    record Line(JsonNode text) {}

    record Result(byte[] audio) {}

    Result generate(Line line) {
        String raw = line.text() == null ? null : line.text().textValue();
        String text = raw == null ? "" : raw.strip();
        if (text.isEmpty()
                || text.codePointCount(0, text.length()) > 80
                || NON_PRINTABLE.matcher(raw).find()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "대본은 한 줄에 1~80자로 적어 주세요.");
        }
        byte[] audio = client.request(ProductPreviewClient.Endpoint.VOICE, Map.of("text", text));
        if (!validWav(audio)) {
            throw new BusinessException(ErrorCode.VOICE_UNAVAILABLE);
        }
        return new Result(audio);
    }

    /** WinRT와 eSpeak NG가 쓰는 PCM 16비트 WAV. fmt 청크는 일반형 16바이트와 확장 길이가 0인 18바이트가 있다. */
    static boolean validWav(byte[] audio) {
        if (audio.length <= 44 || audio.length > MAX_BYTES) {
            return false;
        }
        ByteBuffer data = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN);
        if (data.getInt() != 0x46464952
                || data.getInt() != audio.length - 8
                || data.getInt() != 0x45564157
                || data.getInt() != 0x20746d66) {
            return false;
        }
        int fmt = data.getInt();
        if ((fmt != 16 && fmt != 18) || audio.length <= 28 + fmt || data.getShort() != 1) {
            return false;
        }
        int channels = data.getShort();
        int sampleRate = data.getInt();
        if ((channels != 1 && channels != 2)
                || sampleRate < 8000
                || sampleRate > 48000
                || data.getInt() != sampleRate * channels * 2
                || data.getShort() != channels * 2
                || data.getShort() != 16
                || (fmt == 18 && data.getShort() != 0)) {
            return false;
        }
        return data.getInt() == 0x61746164
                && data.getInt() == data.remaining()
                && data.remaining() % (channels * 2) == 0;
    }
}
