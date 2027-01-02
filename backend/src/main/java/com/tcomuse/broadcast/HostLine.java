package com.tcomuse.broadcast;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.Locale;

/**
 * AI 진행자의 한마디. 이 방송을 보는 모두의 화면이 이대로 말하고 움직인다. 소식 {@code HOST_LINE}에도 이 모양으로 담는다.
 *
 * @param id 말할 때마다 다르다. 같은 문장을 다시 말해도 새 번호다
 * @param sounds 이어서 틀 소리. 비어 있으면 소리를 만들지 못한 말이라 자막만 나온다
 * @param startsInMs 화면이 받은 때부터 이만큼 뒤에 말을 시작한다. 이미 시작한 말이면 음수다. 두 시계가 달라도 맞게 하려고 시각을 보내지 않는다
 * @param faces 말하는 동안의 표정. 첫 표정은 0에서 시작한다
 * @param energy 목소리와 몸짓의 기운. 평소가 1이고 속상한 이야기를 들으면 내려간다
 * @param productId 무엇에 대한 말인지. 상품과 상관없으면 {@code null}이다
 * @param replyTo 손님에게 답하는 말이면 그 손님의 글
 */
record HostLine(
        String id,
        String text,
        List<Sound> sounds,
        long startsInMs,
        long durationMs,
        List<Face> faces,
        double energy,
        Gesture gesture,
        Long productId,
        ReplyTo replyTo) {

    /** {@code ms}는 소리의 길이다. */
    record Sound(String url, long ms) {}

    /** {@code atMs}는 말을 시작한 때부터 센다. */
    record Face(long atMs, Emotion emotion) {}

    record ReplyTo(String nickname, String text) {}

    HostLine startingIn(long ms) {
        return new HostLine(
                id, text, sounds, ms, durationMs, faces, energy, gesture, productId, replyTo);
    }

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

        @JsonCreator
        static Emotion of(String json) {
            return valueOf(json.toUpperCase(Locale.ROOT));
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

        @JsonCreator
        static Gesture of(String json) {
            return valueOf(json.toUpperCase(Locale.ROOT));
        }
    }
}
