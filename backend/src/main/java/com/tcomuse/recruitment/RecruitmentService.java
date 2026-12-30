package com.tcomuse.recruitment;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 기업이 쇼호스트를 모집하고(R-902), 쇼호스트가 지원한다(R-903). */
@Service
@Transactional(readOnly = true)
class RecruitmentService {

    private static final int PAGE_SIZE = 30;

    /** 방송하는 날은 한국의 하루다. */
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final RecruitmentStore store;
    private final ClosedRecruitmentNotifier notifier;

    RecruitmentService(RecruitmentStore store, ClosedRecruitmentNotifier notifier) {
        this.store = store;
        this.notifier = notifier;
    }

    RecruitmentPageResponse findOpen(long showhostId, long before) {
        return RecruitmentPageResponse.of(
                store.findOpenBefore(showhostId, before, PAGE_SIZE + 1), PAGE_SIZE);
    }

    List<RecruitmentResponse> findMine(long companyId) {
        return store.findAll(companyId);
    }

    List<RecruitmentResponse> findApplied(long showhostId) {
        return store.findApplied(showhostId);
    }

    /** 기업은 자기 글만 본다. 다른 기업의 글도 없는 글과 똑같이 답한다. 보수를 다른 기업에 알리지 않으려는 것이다. */
    RecruitmentResponse find(CurrentMember me, long id) {
        Optional<RecruitmentResponse> found =
                me.role() == Role.SHOWHOST ? store.find(me.id(), id) : store.findOwn(me.id(), id);
        return found.orElseThrow(RecruitmentService::missing);
    }

    @Transactional
    RecruitmentResponse post(long companyId, UUID requestId, RecruitmentRequest request) {
        RecruitmentRequest written = tidy(request);
        // 답을 못 받아 다시 온 요청이면, 그사이 마감 시각이 지났어도 처음의 답을 준다.
        Optional<RecruitmentResponse> earlier = store.findPosted(companyId, requestId);
        if (earlier.isPresent()) {
            return sameAnswer(earlier.get(), written);
        }
        checkDates(written);
        if (!store.ownsAll(companyId, written.productIds())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        boolean added = store.add(companyId, requestId, written);
        RecruitmentResponse saved = store.findPosted(companyId, requestId).orElseThrow();
        return added ? saved : sameAnswer(saved, written);
    }

    @Transactional
    RecruitmentResponse close(long companyId, long id) {
        boolean closedNow = store.close(companyId, id);
        RecruitmentResponse recruitment =
                store.findOwn(companyId, id).orElseThrow(RecruitmentService::missing);
        if (closedNow) {
            notifier.announce(recruitment);
        }
        return recruitment;
    }

    List<ApplicantResponse> findApplicants(long companyId, long id) {
        store.findOwn(companyId, id).orElseThrow(RecruitmentService::missing);
        return store.findApplicants(id);
    }

    @Transactional
    RecruitmentResponse apply(long showhostId, long id, ApplicationRequest request) {
        String message = tidy(request.message());
        if (store.holdOpen(id)) {
            store.apply(showhostId, id, message);
        }
        RecruitmentResponse recruitment =
                store.find(showhostId, id).orElseThrow(RecruitmentService::missing);
        // 답을 못 받아 다시 온 요청이면, 그사이 마감됐어도 처음의 답을 준다.
        if (recruitment.application() == null) {
            throw new BusinessException(ErrorCode.RECRUITMENT_CLOSED);
        }
        if (!Objects.equals(recruitment.application().message(), message)) {
            throw new BusinessException(ErrorCode.ALREADY_APPLIED);
        }
        return recruitment;
    }

    /** 적지 않은 한마디는 {@code null}이다. */
    private static String tidy(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        rejectNul(message, "한마디에 저장할 수 없는 글자가 있습니다.");
        return message.strip();
    }

    private static void rejectNul(String text, String problem) {
        // PostgreSQL의 글자에는 NUL을 담지 못한다.
        if (text.indexOf('\0') >= 0) {
            throw invalid(problem);
        }
    }

    private static RecruitmentRequest tidy(RecruitmentRequest request) {
        if (new HashSet<>(request.productIds()).size() != request.productIds().size()) {
            throw invalid("같은 상품을 두 번 담을 수 없습니다.");
        }
        rejectNul(request.description(), "원하는 방송 모습에 저장할 수 없는 글자가 있습니다.");
        return new RecruitmentRequest(
                request.productIds(),
                request.broadcastOn(),
                request.pay(),
                request.description().strip(),
                // DB는 마이크로초까지만 적는다. 다시 온 요청과 견줄 수 있게 자른다.
                request.applyUntil().truncatedTo(ChronoUnit.MILLIS));
    }

    private static void checkDates(RecruitmentRequest written) {
        Instant now = Instant.now();
        LocalDate today = LocalDate.ofInstant(now, KOREA);
        LocalDate day = written.broadcastOn();
        if (day.isBefore(today) || day.isAfter(today.plusYears(1))) {
            throw invalid("방송 날짜는 오늘부터 1년 안에서 고를 수 있습니다.");
        }
        if (!written.applyUntil().isAfter(now)) {
            throw invalid("마감 시각은 지금보다 뒤여야 합니다.");
        }
        if (!written.applyUntil().isBefore(day.plusDays(1).atStartOfDay(KOREA).toInstant())) {
            throw invalid("마감 시각은 방송하는 날을 넘길 수 없습니다.");
        }
    }

    private static RecruitmentResponse sameAnswer(
            RecruitmentResponse earlier, RecruitmentRequest written) {
        boolean same =
                earlier.broadcastOn().equals(written.broadcastOn())
                        && earlier.pay() == written.pay()
                        && earlier.description().equals(written.description())
                        && earlier.applyUntil().equals(written.applyUntil())
                        && earlier.products().stream()
                                .map(RecruitmentResponse.Product::id)
                                .toList()
                                .equals(written.productIds());
        if (!same) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }
        return earlier;
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }

    private static BusinessException missing() {
        return new BusinessException(ErrorCode.NOT_FOUND, "없는 모집 글입니다.");
    }
}
