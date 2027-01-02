package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Question;
import java.time.Instant;
import java.util.List;

/**
 * AI에게 맡긴 방송 한 줄. 아직 없는 것은 {@code null}이다.
 *
 * @param createdAt 맡긴 때. 시작 시각은 이때부터 하루 뒤로만 고른다
 * @param failedTries 지금 단계에서 AI가 잇따라 실패한 횟수
 */
record AiBroadcast(
        long broadcastId,
        long companyId,
        Instant startsAt,
        List<Question> questions,
        Instant answeredAt,
        AiScript script,
        Instant approvedAt,
        int failedTries,
        Instant createdAt) {

    /** 맡긴 뒤 켜지기 전까지의 단계. 표에 적지 않고 채워진 칸으로 안다. */
    enum Step {
        /** AI가 상품을 읽고 물을 것을 찾는다. */
        READING,
        /** 기업의 답을 기다린다. */
        ASKING,
        /** AI가 대본을 쓴다. */
        WRITING,
        /** 기업의 승인을 기다린다. */
        REVIEWING,
        /** 정한 시각을 기다린다. */
        APPROVED
    }

    Step step() {
        if (approvedAt != null) {
            return Step.APPROVED;
        }
        if (script != null) {
            return Step.REVIEWING;
        }
        if (answeredAt != null) {
            return Step.WRITING;
        }
        return questions == null ? Step.READING : Step.ASKING;
    }
}
