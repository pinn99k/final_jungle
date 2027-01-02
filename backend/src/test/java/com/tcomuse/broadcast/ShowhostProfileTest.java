package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tcomuse.global.error.BusinessException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ShowhostProfileTest {
    @Test
    @DisplayName("T-364-2 영상 번호만 남기고 잘못된 주소와 경력을 거절한다")
    void validate() {
        String id = "AbCdEf01_-2";
        for (String prefix :
                List.of(
                        "https://www.youtube.com/watch?v=",
                        "https://youtu.be/",
                        "https://m.youtube.com/shorts/",
                        "https://youtube.com/live/")) {
            assertThat(new ShowhostProfile(null, prefix + id, 0L).videoId()).isEqualTo(id);
        }
        for (String url :
                List.of(
                        "http://youtu.be/" + id,
                        "https://youtu.be.evil.test/" + id,
                        "https://a@youtu.be/" + id,
                        "https://youtube.com/watch?v=" + id + "&v=" + id,
                        "https://youtu.be/short",
                        "https://youtube.com/@channel",
                        "javascript:alert(1)",
                        "a b")) {
            assertThatThrownBy(() -> new ShowhostProfile(null, url, 0L).videoId())
                    .isInstanceOf(BusinessException.class);
        }
        assertThat(new ShowhostProfile("가".repeat(500), null, 0L).checkedCareer()).hasSize(500);
        for (String career : List.of("가".repeat(501), "가\0")) {
            assertThatThrownBy(() -> new ShowhostProfile(career, null, 0L).checkedCareer())
                    .isInstanceOf(BusinessException.class);
        }
    }
}
