package com.tcomuse.order;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 토스 창이 화면에 돌려준 값. */
record ConfirmRequest(
        @NotBlank(message = "결제 번호가 필요합니다.")
                @Size(max = 200, message = "결제 번호가 너무 깁니다.")
                // 토스를 부르는 주소에 들어간다. 주소의 뜻을 바꾸는 글자는 받지 않는다.
                @Pattern(regexp = "[A-Za-z0-9_+=~-]*", message = "결제 번호의 모양이 올바르지 않습니다.")
                String paymentKey,
        @NotNull(message = "금액이 필요합니다.") Integer amount) {}
