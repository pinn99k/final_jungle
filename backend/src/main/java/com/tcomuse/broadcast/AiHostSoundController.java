package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** AI 진행자의 소리를 손님에게 건넨다. ai-engine은 바깥에서 부를 수 없는 서버다. */
@RestController
class AiHostSoundController {

    private static final Pattern KEY = Pattern.compile("[0-9a-f]{32}");

    private static final MediaType MP3 = MediaType.parseMediaType("audio/mpeg");

    private final AiHostSounds sounds;

    AiHostSoundController(AiHostSounds sounds) {
        this.sounds = sounds;
    }

    @GetMapping("/api/broadcasts/{id}/host-sounds/{key}")
    ResponseEntity<byte[]> get(@PathVariable long id, @PathVariable String key) {
        if (!KEY.matcher(key).matches()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "없는 소리입니다.");
        }
        return ResponseEntity.ok()
                .contentType(MP3)
                // 이름이 글과 목소리로 정해져 내용이 바뀌지 않는다.
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic().immutable())
                .body(sounds.get(id, key));
    }
}
