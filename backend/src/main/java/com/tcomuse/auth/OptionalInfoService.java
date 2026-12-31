package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** 맞춤 추천에 쓰려고 동의를 받아 모으는 정보(#407). 추천 말고 다른 곳에서 읽으려면 동의를 따로 받아야 한다. */
@Service
class OptionalInfoService {

    /** 화면에 보이는 동의 문구의 버전. 문구를 바꾸면 frontend의 {@code api/optionalInfo.ts}와 함께 바꾼다. */
    static final String CONSENT_VERSION = "2026-12-31";

    private static final int FIRST_YEAR = 1900;
    // 만 14세 미만은 보호자의 동의가 있어야 해서 받지 않는다. 태어난 해만으로는 생일이 지났는지 모르므로, 올해 14세가 되는 해까지 받는다.
    private static final int MIN_AGE = 14;
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final OptionalInfoStore store;

    OptionalInfoService(OptionalInfoStore store) {
        this.store = store;
    }

    Optional<OptionalInfoResponse> find(long memberId) {
        return store.find(memberId);
    }

    void save(long memberId, OptionalInfoRequest request) {
        if (!CONSENT_VERSION.equals(request.consent())) {
            throw invalid("동의 내용이 바뀌었습니다. 새로 고친 뒤 다시 확인해 주세요.");
        }
        Integer birthYear = request.birthYear();
        if (birthYear != null
                && (birthYear < FIRST_YEAR || birthYear > Year.now(KOREA).getValue() - MIN_AGE)) {
            throw invalid("출생연도를 다시 골라 주세요.");
        }
        List<String> interests =
                request.interests() == null
                        ? List.of()
                        : request.interests().stream().distinct().toList();
        if (!interests.isEmpty() && !store.categories().containsAll(interests)) {
            throw invalid("관심사를 다시 골라 주세요.");
        }
        store.save(
                memberId, interests, birthYear, request.gender(), CONSENT_VERSION, Instant.now());
    }

    /** 동의를 철회한다. 동의한 때까지 모두 지운다. */
    void withdraw(long memberId) {
        store.delete(memberId);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }
}
