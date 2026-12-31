package com.tcomuse.ailine;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * 말해도 되는지. {@code PASS}일 때만 말한다.
 *
 * @param stage 막은 단계. 막지 않았으면 {@code null}이다
 * @param reason 막은 까닭. 막지 않았으면 {@code null}이다
 * @param fact 어긋난 상품 정보의 이름({@link AiLine#facts}의 모양). 상품 정보와 다를 때만 있다
 */
public record LineResult(Outcome outcome, Integer stage, Reason reason, String fact) {

    public enum Outcome {
        PASS,
        BLOCK,
        /** 제때 확인하지 못했다. 통과가 아니므로 말하지 않는다. */
        UNCHECKED;

        @JsonValue
        String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Reason {
        PROFANITY,
        /** 상품 정보와 다르다. */
        MISMATCH,
        /** 근거가 없다. */
        UNSUPPORTED,
        /** 과장했다. 1단계는 가리지 못한다. */
        EXAGGERATION
    }

    static final LineResult PASSED = new LineResult(Outcome.PASS, null, null, null);
    static final LineResult UNCHECKED = new LineResult(Outcome.UNCHECKED, null, null, null);

    static LineResult blocked(Reason reason, String fact) {
        return new LineResult(Outcome.BLOCK, 1, reason, fact);
    }
}
