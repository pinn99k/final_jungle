package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.util.List;
import java.util.stream.Stream;

/**
 * 손님이 한 말.
 *
 * @param more 찾은 뒤에 이어서 더한 말(R-112). 적은 차례대로다
 */
record Said(String first, List<String> more) {

    static final int LONGEST = 100;

    /** 임시. 화면이 더 받지 않는 수와 같다. */
    static final int MOST_MORE = 5;

    static Said read(String sentence, List<String> more) {
        Said said = new Said(tidy(sentence), more.stream().map(Said::tidy).toList());
        if (said.all().stream().anyMatch(each -> each.isEmpty() || each.length() > LONGEST)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "찾는 말을 100자까지 적어 주세요.");
        }
        if (more.size() > MOST_MORE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "말은 다섯 번까지 더할 수 있습니다.");
        }
        return said;
    }

    /** 보이지 않는 제어 문자는 DB가 받지 않는다. */
    private static String tidy(String written) {
        return written.replaceAll("\\p{Cntrl}", " ").strip();
    }

    List<String> all() {
        return Stream.concat(Stream.of(first), more.stream()).toList();
    }

    String joined() {
        return String.join(" ", all());
    }
}
