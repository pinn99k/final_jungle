package com.tcomuse.broadcast;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 운영자가 방송을 끝낼 때 적는 이유. 앞뒤 빈칸은 지우고 센다. */
record EndByOperatorRequest(
        @NotBlank(message = "끝내는 이유를 적어 주세요.") @Size(max = 200, message = "이유는 200자까지 쓸 수 있습니다.")
                String note) {

    EndByOperatorRequest {
        note = note == null ? null : note.strip();
    }
}
