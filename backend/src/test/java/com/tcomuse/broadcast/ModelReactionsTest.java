package com.tcomuse.broadcast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.tcomuse.broadcast.BroadcastClickController.Click;
import com.tcomuse.broadcast.BroadcastClickController.Type;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class ModelReactionsTest {
    @Test
    @DisplayName("T-320-2 3D는 방향과 확대를 나누고 같은 브라우저는 마지막 조작에서 3분만 센다")
    void uniqueVisits() {
        ModelReactions models = new ModelReactions(mock(JdbcClient.class));
        Instant now = Instant.now();
        for (int i = 0; i < 4; i++) {
            UUID visitor = UUID.randomUUID();
            models.remember(1, click(visitor, Type.MODEL_LEFT), now);
            models.remember(1, click(visitor, Type.MODEL_LEFT), now);
            models.remember(1, click(visitor, Type.MODEL_ZOOM), now);
        }
        UUID fifth = UUID.randomUUID();
        models.remember(2, click(fifth, Type.MODEL_LEFT), now);
        models.remember(1, click(fifth, Type.MODEL_RIGHT), now);
        assertThat(models.counts(1, now)).isEmpty();
        models.remember(1, click(fifth, Type.MODEL_LEFT), now);
        models.remember(1, click(fifth, Type.MODEL_ZOOM), now.plusSeconds(1));
        assertThat(models.counts(1, now)).containsExactly(new ReactionCount(7, "MODEL_LEFT", 5));
        assertThat(models.counts(1, now.plusSeconds(179)))
                .containsExactlyInAnyOrder(
                        new ReactionCount(7, "MODEL_LEFT", 5),
                        new ReactionCount(7, "MODEL_ZOOM", 5));
        assertThat(models.counts(1, now.plusSeconds(180))).isEmpty();
    }

    private Click click(UUID visitor, Type type) {
        return new Click(UUID.randomUUID(), visitor, type, 7L);
    }
}
