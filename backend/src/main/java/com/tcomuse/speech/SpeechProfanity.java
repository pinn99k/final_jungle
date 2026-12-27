package com.tcomuse.speech;

import com.tcomuse.chat.ProfanityFilter;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 쇼호스트의 말에 방송을 끝내는 욕설이 있는지 본다. 끝난 방송은 되돌릴 수 없어서 채팅보다 훨씬 짧은 목록을 쓴다 (docs/adr.md #0000). */
@Component
class SpeechProfanity {

    private final ProfanityFilter filter;

    @Autowired
    SpeechProfanity() {
        this("speech/profanity.yml");
    }

    SpeechProfanity(String list) {
        filter = new ProfanityFilter(list);
    }

    /** 처음 걸린 말. 쉬지 않고 말하면 받아쓰기가 3초마다 줄을 나누므로 {@code before}(바로 앞줄, 없으면 빈 글)를 이어서도 본다. */
    Optional<String> find(String before, String text) {
        return filter.find(text).or(() -> filter.find(before + " " + text));
    }
}
