package com.tcomuse.broadcast;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * 진행자의 목소리로 미리 만들어 둔 소리. 임시(#315): 할 말을 그 자리에서 소리로 만드는 일이 이것을 대신한다.
 *
 * <p>폴더에 {@code voices.json}(문장의 열쇠와 길이 ms)과 {@code 열쇠.mp3}를 둔다. 문장이 한 글자라도 다르면 열쇠가 달라, 가격이 바뀐 뒤에 옛
 * 가격을 읽는 소리를 틀지 않는다.
 */
@Component
class AiHostVoices {

    /**
     * @param pauses 말을 끊어도 되는 곳(ms). 없으면 비어 있다
     */
    record Voice(String url, long durationMs, List<Long> pauses) {}

    private static final Logger log = LoggerFactory.getLogger(AiHostVoices.class);

    private final Path folder;
    private final ObjectMapper json;

    private FileTime readAt;
    private Map<String, Long> durations = Map.of();
    private Map<String, List<Long>> pauses = Map.of();

    AiHostVoices(@Value("${app.ai-broadcast.voice-dir}") String folder, ObjectMapper json) {
        this.folder = folder.isBlank() ? null : Path.of(folder);
        this.json = json;
    }

    Optional<Voice> find(String text) {
        String key = keyOf(text);
        return Optional.ofNullable(durations().get(key))
                .map(duration ->
                        new Voice(
                                "/api/host-voices/" + key + ".mp3",
                                duration,
                                pauses.getOrDefault(key, List.of())));
    }

    Optional<Resource> file(String key) {
        return durations().containsKey(key)
                ? Optional.of(new FileSystemResource(folder.resolve(key + ".mp3")))
                : Optional.empty();
    }

    /** 방송 중에 소리를 더해도 바로 쓴다. */
    private synchronized Map<String, Long> durations() {
        if (folder == null) {
            return durations;
        }
        Path list = folder.resolve("voices.json");
        try {
            if (!Files.exists(list)) {
                return Map.of();
            }
            FileTime changedAt = Files.getLastModifiedTime(list);
            if (!changedAt.equals(readAt)) {
                durations = json.readValue(list.toFile(), new TypeReference<>() {});
                Path rests = folder.resolve("pauses.json");
                pauses =
                        Files.exists(rests)
                                ? json.readValue(rests.toFile(), new TypeReference<>() {})
                                : Map.of();
                readAt = changedAt;
            }
            return durations;
        } catch (IOException e) {
            // 소리를 더하는 중이면 덜 적힌 목록을 읽을 수 있다. 소리 때문에 방송이 멈추지 않게 앞의 목록을 쓴다.
            log.warn("진행자의 소리 목록을 읽지 못해 앞의 것을 씀: {}", e.getClass().getSimpleName());
            return durations;
        }
    }

    static String keyOf(String text) {
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
