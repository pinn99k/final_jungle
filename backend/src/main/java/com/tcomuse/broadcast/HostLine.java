package com.tcomuse.broadcast;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * AI 진행자의 한마디. 이 방송을 보는 모두의 화면이 이대로 말하고 움직인다. 소식 {@code HOST_LINE}에도 이 모양으로 담는다.
 *
 * @param id 말할 때마다 다르다. 같은 문장을 다시 말해도 새 번호다
 * @param audioUrl 미리 만든 소리. 없으면 {@code null}이고 화면이 읽는다
 * @param startedAt 말을 시작한 시각(ms). 중간에 들어온 화면이 여기에 맞춘다
 * @param productId 무엇에 대한 말인지. 상품과 상관없으면 {@code null}이다
 * @param replyTo 손님에게 답하는 말이면 그 손님의 글
 */
record HostLine(
        String id,
        String text,
        String audioUrl,
        long startedAt,
        long durationMs,
        Emotion emotion,
        Gesture gesture,
        Long productId,
        ReplyTo replyTo) {

    record ReplyTo(String nickname, String text) {}

    enum Emotion {
        NEUTRAL,
        RELAXED,
        HAPPY,
        SURPRISED,
        SAD;

        @JsonValue
        String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    enum Gesture {
        IDLE,
        GREET,
        SHOW,
        NOD,
        THINK,
        BOW;

        @JsonValue
        String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
