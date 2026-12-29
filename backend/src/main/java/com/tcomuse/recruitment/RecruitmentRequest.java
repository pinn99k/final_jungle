package com.tcomuse.recruitment;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 모집 글을 올릴 때 적는 것.
 *
 * @param productIds 이 순서가 소개할 순서다
 * @param broadcastOn 방송할 한국 날짜
 * @param pay 방송 한 번의 보수
 * @param description 원하는 방송 모습
 * @param applyUntil 지원을 받는 마지막 시각
 */
record RecruitmentRequest(
        @NotNull(message = "소개할 상품을 골라 주세요.")
                @Size(min = 1, max = 50, message = "상품은 1개부터 50개까지 담을 수 있습니다.")
                List<@NotNull(message = "상품 번호가 비어 있습니다.") Long> productIds,
        @NotNull(message = "방송할 날짜를 골라 주세요.") LocalDate broadcastOn,
        @NotNull(message = "보수를 적어 주세요.")
                @Min(value = 1, message = "보수는 1원부터 적을 수 있습니다.")
                @Max(value = 100_000_000, message = "보수는 1억 원까지 적을 수 있습니다.")
                Integer pay,
        @NotBlank(message = "원하는 방송 모습을 적어 주세요.")
                @Size(max = 1000, message = "원하는 방송 모습은 1,000자까지 쓸 수 있습니다.")
                String description,
        @NotNull(message = "마감 시각을 골라 주세요.") Instant applyUntil) {}
