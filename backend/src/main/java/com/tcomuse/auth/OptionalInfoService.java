package com.tcomuse.auth;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final ActiveMembers activeMembers;

    OptionalInfoService(OptionalInfoStore store, ActiveMembers activeMembers) {
        this.store = store;
        this.activeMembers = activeMembers;
    }

    Optional<OptionalInfoResponse> find(long memberId) {
        return store.find(memberId);
    }

    /** 새로 동의하고 적는다. */
    @Transactional
    void agree(long memberId, OptionalInfoRequest request) {
        if (!CONSENT_VERSION.equals(request.consent())) {
            throw invalid("동의 내용이 바뀌었습니다. 새로 고친 뒤 다시 확인해 주세요.");
        }
        List<String> interests = checked(request.interests(), request.birthYear());
        activeMembers.requireActive(memberId);
        if (!store.insert(
                memberId,
                interests,
                request.birthYear(),
                request.gender(),
                CONSENT_VERSION,
                Instant.now())) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이미 동의했습니다. 저장된 내용을 확인해 주세요.");
        }
    }

    /** 동의한 것을 고친다. 옛 화면에서 보낸 것이 그사이 철회한 동의를 되살리지 못한다. */
    @Transactional
    void edit(long memberId, OptionalInfoEdit edit) {
        List<String> interests = checked(edit.interests(), edit.birthYear());
        activeMembers.requireActive(memberId);
        if (!store.update(
                memberId, edit.consentedAt(), interests, edit.birthYear(), edit.gender())) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "그사이 동의를 철회했거나 다시 동의했습니다. 저장된 내용을 확인해 주세요.");
        }
    }

    /** 적은 값이 맞는지 보고, 겹친 것을 뺀 관심사를 준다. */
    private List<String> checked(@Nullable List<String> written, @Nullable Integer birthYear) {
        if (birthYear != null
                && (birthYear < FIRST_YEAR || birthYear > Year.now(KOREA).getValue() - MIN_AGE)) {
            throw invalid("출생연도를 다시 골라 주세요.");
        }
        List<String> interests = written == null ? List.of() : written.stream().distinct().toList();
        if (!interests.isEmpty() && !store.categories().containsAll(interests)) {
            throw invalid("관심사를 다시 골라 주세요.");
        }
        return interests;
    }

    /** 동의를 철회한다. 동의한 때까지 모두 지운다. */
    void withdraw(long memberId) {
        store.delete(memberId);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, message);
    }
}
