package com.tcomuse.speech;

import com.tcomuse.chat.ProfanityFilter;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 쇼호스트의 말에 비속어가 있는지, 사과했는지 본다. 채팅에서 막는 말도 함께 건다 (docs/adr.md #225). */
@Component
class SpeechProfanity {

    // 띄어쓰기를 빼고 본다. "죄송합니다만 품절이에요"나 "죄송하지만"은 사과가 아니다. 과일 "사과"와 헷갈리지 않게 말끝까지 적는다.
    private static final Pattern APOLOGY =
            Pattern.compile(
                    "(?:(?:죄송|미안)(?:합니다|해요|했습니다|했어요)"
                            + "|사과(?:드립니다|드려요|드리겠습니다|드릴게요|할게요|하겠습니다)"
                            + "|(?:말)?실수(?:했어요|했습니다|했네요|였어요|였습니다|예요|입니다)"
                            + "|(?:잘못말했|말을잘못했)(?:어요|습니다|네요))"
                            + "(?!만|라고|라는|란)");

    private final ProfanityFilter filter;

    @Autowired
    SpeechProfanity() {
        this("chat/profanity.yml", "speech/profanity.yml");
    }

    SpeechProfanity(String... lists) {
        filter = new ProfanityFilter(lists);
    }

    /**
     * {@code text}에서 걸린 말들. 판매 말은 앞말을 보고 가리기도 하는데 받아쓰기가 3초마다 줄을 나누므로 앞말은 {@code before}(바로 앞줄, 없으면
     * 빈 글)에서도 본다.
     */
    List<String> find(String before, String text) {
        return filter.findSpoken(before, text);
    }

    boolean apologizes(String text) {
        return APOLOGY.matcher(text.replaceAll("\\s+", "")).find();
    }

    /** 비속어를 하고 바로 뒤이어 사과했는가. 시청자도 그 사과를 들었으므로 걸지 않는다. */
    boolean apologizesAfterwards(String text) {
        String[] words = text.strip().split("\\s+");
        for (int i = words.length - 1; i > 0; i--) {
            String rest = String.join(" ", List.of(words).subList(i, words.length));
            if (!find(words[i - 1], rest).isEmpty()) {
                return false;
            }
            if (apologizes(rest)) {
                return true;
            }
        }
        return false;
    }
}
