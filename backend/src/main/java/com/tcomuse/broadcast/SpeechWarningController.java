package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 진행 화면의 경고. 그 방송의 진행자만 부를 수 있다. */
@RestController
@RequestMapping("/api/broadcasts/{id}/speech-warnings")
class SpeechWarningController {

    private final SpeechWarnings warnings;

    SpeechWarningController(SpeechWarnings warnings) {
        this.warnings = warnings;
    }

    @GetMapping
    ApiResponse<SpeechWarnings.ForHost> open(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(warnings.forHost(id, me.id()));
    }

    /**
     * @param ids 화면에 보이던 경고. 그사이 새로 걸린 말은 풀지 않는다
     * @param lost 말을 듣는 길이 끊겨 화면이 저절로 푸는가. 아니면 쇼호스트가 누른 것이다
     */
    record Release(@NotEmpty @Size(max = 200) List<@NotNull Long> ids, boolean lost) {}

    @PostMapping("/release")
    ApiResponse<SpeechWarnings.ForHost> release(
            @PathVariable long id, @Valid @RequestBody Release request, CurrentMember me) {
        return ApiResponse.ok(warnings.release(id, me.id(), request.ids(), request.lost()));
    }
}
