package com.tcomuse.broadcast;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 방송을 만들 때 필요한 것. {@code hostId}는 방송을 켤 사람이고, 자기 번호면 기업이 직접 켠다. {@code productIds}의 순서가 소개할 순서다.
 */
record BookingRequest(
        @NotBlank(message = "제목을 적어 주세요.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.")
                String title,
        @NotNull(message = "누가 방송할지 골라 주세요.") Long hostId,
        boolean aiHosted,
        @NotNull(message = "상품 목록이 없습니다.") @Size(max = 50, message = "상품은 50개까지 담을 수 있습니다.")
                List<@NotNull(message = "상품 번호가 비어 있습니다.") Long> productIds) {}
