package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 방송을 맡긴 기업이 끝난 뒤 쇼호스트를 평가한다(R-907). */
@Service
class BroadcastReviewService {

    /**
     * @param canReview 읽는 사람이 지금 평가를 남길 수 있다
     * @param review 아직 없으면 {@code null}이다
     */
    record Reviewed(boolean canReview, BroadcastReview review) {}

    /**
     * @param stars 정수로 받으면 5.9가 검사 전에 5로 잘려 저장된다. 평가는 고칠 수 없어 소수를 그대로 받아 막는다
     * @param message 적지 않아도 된다
     */
    record Written(
            @NotNull(message = "별점을 골라 주세요.")
                    @Min(value = 1, message = "별점은 1점부터 5점까지입니다.")
                    @Max(value = 5, message = "별점은 1점부터 5점까지입니다.")
                    @Digits(integer = 1, fraction = 0, message = "별점은 1점부터 5점까지입니다.")
                    BigDecimal stars,
            @Size(max = 500, message = "한마디는 500자까지 쓸 수 있습니다.") String message) {}

    private final BroadcastRepository broadcasts;
    private final BroadcastReviewStore reviews;

    BroadcastReviewService(BroadcastRepository broadcasts, BroadcastReviewStore reviews) {
        this.broadcasts = broadcasts;
        this.reviews = reviews;
    }

    @Transactional(readOnly = true)
    Reviewed find(long id, CurrentMember me) {
        Broadcast broadcast =
                ended(
                        me.role() == Role.COMPANY
                                ? broadcasts.findByIdAndCompanyId(id, me.id())
                                : broadcasts.findByIdAndHostId(id, me.id()));
        BroadcastReview review = reviews.find(id).orElse(null);
        // 쇼호스트가 읽거나 기업이 직접 진행했으면 읽는 사람이 곧 진행한 사람이다.
        return new Reviewed(review == null && broadcast.getHostId() != me.id(), review);
    }

    @Transactional
    Reviewed review(long companyId, long id, Written written) {
        Broadcast broadcast = ended(broadcasts.findByIdAndCompanyId(id, companyId));
        if (broadcast.getHostId() == companyId) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "직접 진행한 방송에는 평가를 남길 수 없습니다.");
        }
        int stars = written.stars().intValueExact();
        String message = tidy(written.message());
        reviews.add(id, stars, message);
        BroadcastReview review = reviews.find(id).orElseThrow();
        // 답을 못 받아 다시 온 요청이면 처음의 답을 준다.
        if (review.stars() != stars || !Objects.equals(review.message(), message)) {
            throw new BusinessException(ErrorCode.ALREADY_REVIEWED);
        }
        return new Reviewed(false, review);
    }

    private static Broadcast ended(Optional<Broadcast> mine) {
        Broadcast broadcast =
                mine.orElseThrow(
                        () -> new BusinessException(ErrorCode.NOT_FOUND, "방송을 찾을 수 없습니다."));
        if (broadcast.getStatus() != BroadcastStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "방송이 끝나면 평가할 수 있습니다.");
        }
        return broadcast;
    }

    /** 적지 않은 한마디는 {@code null}이다. */
    private static String tidy(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        // PostgreSQL의 글자에는 NUL을 담지 못한다.
        if (message.indexOf('\0') >= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "한마디에 저장할 수 없는 글자가 있습니다.");
        }
        return message.strip();
    }
}
