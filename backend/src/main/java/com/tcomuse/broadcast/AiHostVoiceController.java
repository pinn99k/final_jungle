package com.tcomuse.broadcast;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 미리 만든 진행자의 소리를 준다. */
@RestController
class AiHostVoiceController {

    private final AiHostVoices voices;

    AiHostVoiceController(AiHostVoices voices) {
        this.voices = voices;
    }

    @GetMapping("/api/host-voices/{key}.mp3")
    ResponseEntity<Resource> voice(@PathVariable String key) {
        return voices.file(key)
                .map(file ->
                        ResponseEntity.ok()
                                .contentType(MediaType.parseMediaType("audio/mpeg"))
                                .body(file))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "없는 소리입니다."));
    }
}
