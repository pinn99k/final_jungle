package com.tcomuse.speech;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 앞의 둘은 진행 화면이, {@code /internal} 두 개는 AI 엔진이 부른다. 로드밸런서는 {@code /internal}을 여기로 보내지 않는다. */
@RestController
class SpeechController {

    private final SpeechService service;

    SpeechController(SpeechService service) {
        this.service = service;
    }

    @PostMapping("/api/broadcasts/{id}/speech-ticket")
    ApiResponse<SpeechService.Ticket> ticket(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.issue(id, me.id()).orElse(null));
    }

    record Heard(boolean listening) {}

    @GetMapping("/api/broadcasts/{id}/speech-listening")
    ApiResponse<Heard> listening(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(new Heard(service.isListening(id, me.id())));
    }

    /**
     * @param listening 받아쓰기를 열어 지금 듣고 있는가. 열기 전에 표만 확인할 때는 보내지 않는다
     */
    record Check(@NotBlank String ticket, Boolean listening) {}

    record Checked(long broadcastId) {}

    @PostMapping("/internal/speech/check")
    ApiResponse<Checked> check(@Valid @RequestBody Check request) {
        return ApiResponse.ok(
                new Checked(
                        Boolean.TRUE.equals(request.listening())
                                ? service.stillListening(request.ticket())
                                : service.check(request.ticket())));
    }

    /**
     * 더 바뀌지 않는 글자 한 줄.
     *
     * @param lineId 답을 못 받아 다시 보낸 줄은 번호가 같다
     * @param spokenAt 이 줄을 말하기 시작한 때
     */
    record Line(
            @NotBlank String ticket,
            @NotNull UUID lineId,
            @NotNull Instant spokenAt,
            @NotBlank String text) {

        // 로그에 실수로 찍혀도 표와 말한 글자가 남지 않게 한다.
        @Override
        public String toString() {
            return "Line[lineId=" + lineId + "]";
        }
    }

    @PostMapping("/internal/speech/lines")
    ApiResponse<Void> hear(@Valid @RequestBody Line line) {
        service.hear(line.ticket(), line.lineId(), line.spokenAt(), line.text());
        return ApiResponse.ok();
    }
}
