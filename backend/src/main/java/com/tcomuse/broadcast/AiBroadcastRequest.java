package com.tcomuse.broadcast;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** AI에게 방송을 맡길 때 필요한 것. {@code startsAt}은 승인한 방송이 저절로 켜지는 때다. */
record AiBroadcastRequest(
        @NotBlank(message = "제목을 적어 주세요.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
                String title,
        @NotEmpty(message = "소개할 상품을 골라 주세요.") @Size(max = 50, message = "상품은 50개까지 담을 수 있습니다.")
                List<@NotNull(message = "상품 번호가 비어 있습니다.") Long> productIds,
        @NotNull(message = "시작 시각을 골라 주세요.") Instant startsAt) {}
