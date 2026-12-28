package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 어디까지 보여 줬는지. 이 상품 다음부터 이어서 찾는다.
 *
 * @param rank {@link Step#REST}에서 얼마나 맞는지. 다른 단계에서는 0이다
 */
record Place(Step step, int rank, long id) {

    enum Step {
        /** 모두 맞고 재고가 있고 방송 중이다. */
        LIVE,
        /** 모두 맞고 재고가 있다. */
        RECENT,
        /** 품절이거나 덜 맞는다. */
        REST
    }

    static final Place START = startOf(Step.LIVE);

    static Place startOf(Step step) {
        return new Place(step, Integer.MAX_VALUE, Long.MAX_VALUE);
    }

    private static final Pattern WRITTEN = Pattern.compile("([0-2])-([0-9]{1,9})-([0-9]{1,18})");

    /** 화면은 이 글을 읽지 않고 그대로 돌려보낸다. */
    @Override
    public String toString() {
        return step.ordinal() + "-" + rank + "-" + id;
    }

    static Place read(String written) {
        if (written == null) {
            return START;
        }
        Matcher place = WRITTEN.matcher(written);
        if (!place.matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이어서 찾을 자리가 올바르지 않습니다.");
        }
        return new Place(
                Step.values()[Integer.parseInt(place.group(1))],
                Integer.parseInt(place.group(2)),
                Long.parseLong(place.group(3)));
    }
}
