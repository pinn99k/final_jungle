package com.tcomuse.speech;

import com.tcomuse.broadcast.SpeechAvailability;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class SpeechSettings implements SpeechAvailability {
    public record State(boolean enabled, boolean serverEnabled, long revision) {
        public boolean active() {
            return enabled && serverEnabled;
        }
    }

    private final JdbcClient jdbc;
    private final boolean serverEnabled;

    SpeechSettings(JdbcClient jdbc, @Value("${app.speech.enabled}") boolean serverEnabled) {
        this.jdbc = jdbc;
        this.serverEnabled = serverEnabled;
    }

    @Override
    public boolean active() {
        return current().active();
    }

    public State current() {
        return read(jdbc.sql("SELECT enabled, revision FROM speech_settings WHERE id = 1"));
    }

    State change(boolean enabled) {
        // 같은 요청이 다시 와도 듣고 있던 연결은 끊지 않는다.
        return read(
                jdbc.sql(
                                """
                                UPDATE speech_settings
                                SET enabled = :enabled,
                                    revision = revision + CASE WHEN enabled = :enabled THEN 0 ELSE 1 END
                                WHERE id = 1
                                RETURNING enabled, revision
                                """)
                        .param("enabled", enabled));
    }

    private State read(JdbcClient.StatementSpec statement) {
        return statement
                .query((rs, row) ->
                        new State(rs.getBoolean("enabled"), serverEnabled, rs.getLong("revision")))
                .single();
    }
}
