package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 목록에서 상품이 놓인 자리. 이 자리의 다음부터 이어 읽는다.
 *
 * @param key 가격순이면 가격, 인기순이면 산 사람 수. 최신순은 번호만으로 자리를 알아 0이다
 */
record ProductPlace(long key, long id) {

    private static final Pattern WRITTEN = Pattern.compile("(?:([0-9]{1,10})-)?([0-9]{1,18})");

    static ProductPlace startOf(ProductSort sort) {
        return new ProductPlace(sort == ProductSort.PRICE_LOW ? 0 : Long.MAX_VALUE, Long.MAX_VALUE);
    }

    /** 화면은 이 글을 읽지 않고 그대로 돌려보낸다. */
    @Override
    public String toString() {
        return key == 0 ? "" + id : key + "-" + id;
    }

    static ProductPlace read(String written) {
        Matcher place = WRITTEN.matcher(written);
        if (!place.matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이어서 볼 자리가 올바르지 않습니다.");
        }
        return new ProductPlace(
                place.group(1) == null ? 0 : Long.parseLong(place.group(1)),
                Long.parseLong(place.group(2)));
    }
}
