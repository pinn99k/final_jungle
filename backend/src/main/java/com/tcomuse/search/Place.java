package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 어디까지 보여 줬는지. 이 상품 다음부터 이어서 찾는다.
 *
 * @param way 처음에 어떻게 찾았는지. 이어서도 이것으로만 찾는다
 * @param word {@link Way#NAME}에서 몇 번째 말로 찾았는지. 다른 때는 0이다
 * @param onlyNarrow 종류의 일부("딸기")를 찾아 그것만 보여 주고 있는지
 * @param rank {@link Step#REST}에서 얼마나 맞는지. 다른 단계에서는 0이다
 */
record Place(Way way, int word, boolean onlyNarrow, Step step, int rank, long id) {

    /** 앞의 것으로 찾은 상품이 없을 때 다음 것으로 찾는다. */
    enum Way {
        TAGS,
        SIMILAR,
        /** 뜻이 비슷한 종류에서 색이나 가격을 보지 않는다. */
        SIMILAR_KIND,
        /** 말한 종류에서 색이나 가격을 보지 않는다. */
        KIND,
        NAME
    }

    enum Step {
        /** 모두 맞고 재고가 있고 방송 중이다. */
        LIVE,
        /** 모두 맞고 재고가 있다. */
        RECENT,
        /** 품절이거나 덜 맞는다. */
        REST
    }

    static final Place START = startOf(Way.TAGS);

    private static final Pattern WRITTEN =
            Pattern.compile("([0-4])-([0-9]{1,3})-([01])-([0-2])-([0-9]{1,9})-([0-9]{1,18})");

    static Place startOf(Way way) {
        return startOf(way, 0);
    }

    static Place startOf(Way way, int word) {
        return new Place(way, word, false, Step.LIVE, Integer.MAX_VALUE, Long.MAX_VALUE);
    }

    Place startOf(Step step) {
        return at(step, Integer.MAX_VALUE, Long.MAX_VALUE);
    }

    Place at(Step step, int rank, long id) {
        return new Place(way, word, onlyNarrow, step, rank, id);
    }

    Place withOnlyNarrow() {
        return new Place(way, word, true, step, rank, id);
    }

    /** 화면은 이 글을 읽지 않고 그대로 돌려보낸다. */
    @Override
    public String toString() {
        return "%d-%d-%d-%d-%d-%d"
                .formatted(way.ordinal(), word, onlyNarrow ? 1 : 0, step.ordinal(), rank, id);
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
                Way.values()[Integer.parseInt(place.group(1))],
                Integer.parseInt(place.group(2)),
                place.group(3).equals("1"),
                Step.values()[Integer.parseInt(place.group(4))],
                Integer.parseInt(place.group(5)),
                Long.parseLong(place.group(6)));
    }
}
