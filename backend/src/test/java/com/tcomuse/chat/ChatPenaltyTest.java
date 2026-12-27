package com.tcomuse.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.tcomuse.chat.ChatPenalty.Warning;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChatPenaltyTest {

    @Test
    @DisplayName("T-166 경고마다 쉬는 시간은 10초 세 번, 1분 세 번이다")
    void rests() {
        assertThat(ChatPenalty.rests().stream().map(Duration::toSeconds))
                .containsExactly(10L, 10L, 10L, 60L, 60L, 60L);
    }

    @Test
    @DisplayName("T-166 몇 번을 넘기면 무엇이 달라지는지 경고와 함께 알린다")
    void warnsWhatComesNext() {
        assertThat(ChatPenalty.warning(1)).contains(new Warning(1, 3, 60L));
        assertThat(ChatPenalty.warning(3)).contains(new Warning(3, 3, 60L));
        assertThat(ChatPenalty.warning(4)).contains(new Warning(4, 6, null));
        assertThat(ChatPenalty.warning(6)).contains(new Warning(6, 6, null));
        assertThat(ChatPenalty.warning(7)).isEmpty();
    }
}
