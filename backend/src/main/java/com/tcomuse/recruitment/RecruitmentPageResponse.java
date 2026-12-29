package com.tcomuse.recruitment;

import java.util.List;

/** 모집 글 한 묶음. {@code nextBefore}를 {@code before}로 보내면 다음 묶음이고, 더 없으면 {@code null}이다. */
record RecruitmentPageResponse(List<RecruitmentResponse> recruitments, Long nextBefore) {

    /** 한 개 더 읽어 온 목록을 받는다. 더 있는지를 다시 묻지 않고 안다. */
    static RecruitmentPageResponse of(List<RecruitmentResponse> oneMore, int size) {
        if (oneMore.size() <= size) {
            return new RecruitmentPageResponse(oneMore, null);
        }
        List<RecruitmentResponse> page = oneMore.subList(0, size);
        return new RecruitmentPageResponse(page, page.getLast().id());
    }
}
