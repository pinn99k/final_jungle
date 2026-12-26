package com.tcomuse.broadcast;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** 방송 예약에 필요한 것. {@code productIds}의 순서가 소개할 순서다. */
record BookingRequest(
        @NotBlank(message = "제목을 적어 주세요.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
                String title,
        @NotNull(message = "방송할 시각을 정해 주세요.") Instant scheduledAt,
        @NotNull(message = "쇼호스트를 골라 주세요.") Long hostId,
        @NotNull(message = "상품 목록이 없습니다.") @Size(max = 50, message = "상품은 50개까지 담을 수 있습니다.")
                List<@NotNull(message = "상품 번호가 비어 있습니다.") Long> productIds) {}
