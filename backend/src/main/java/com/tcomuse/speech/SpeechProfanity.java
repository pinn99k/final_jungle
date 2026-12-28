package com.tcomuse.speech;

import com.tcomuse.chat.ProfanityFilter;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** 쇼호스트의 말에 방송을 끝내는 욕설이 있는지 본다. 끝난 방송은 되돌릴 수 없어서 채팅보다 훨씬 짧은 목록을 쓴다 (docs/adr.md #225). */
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

    /**
     * {@code text}에서 처음 걸린 말. 판매 말은 앞말을 보고 가리기도 하는데 받아쓰기가 3초마다 줄을 나누므로 앞말은 {@code before}(바로 앞줄,
     * 없으면 빈 글)에서도 본다.
     */
    Optional<String> find(String before, String text) {
        return filter.findSpoken(before, text);
    }
}
