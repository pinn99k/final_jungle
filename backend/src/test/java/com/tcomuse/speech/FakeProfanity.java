package com.tcomuse.speech;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 욕설 대신 지어낸 말로 소리를 꺼 본다. */
@TestConfiguration
public class FakeProfanity {

    @Bean
    @Primary
    SpeechProfanity fakeSpeechProfanity() {
        return new SpeechProfanity("speech/fake-profanity.yml");
    }
}
