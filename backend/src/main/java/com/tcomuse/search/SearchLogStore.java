package com.tcomuse.search;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Types;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 찾은 문장과 고른 결과를 남긴다. 사전에 없는 말을 찾아 더하는 데 쓴다. */
@Repository
class SearchLogStore {

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    SearchLogStore(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    void add(Said said, Understood understood, SearchResponse answer) {
        String sentence = said.joined();
        jdbc.sql(
                        """
                        INSERT INTO search_logs
                            (id, sentence, understood, match, product_count, live_broadcast_id, searched_at)
                        VALUES (:id, :sentence, CAST(:understood AS jsonb), :match, :count, :live, now())
                        """)
                .param("id", answer.id())
                // 이어서 한 말까지 모두 읽은 것은 understood에 있다. 칸은 100자다.
                .param("sentence", sentence.substring(0, Math.min(sentence.length(), Said.LONGEST)))
                .param("understood", write(new Record(understood)))
                .param("match", answer.match().name())
                .param("count", answer.products().size())
                .param(
                        "live",
                        answer.live() == null ? null : answer.live().broadcastId(),
                        Types.BIGINT)
                .update();
    }

    private record Record(Understood understood) {}

    /** 처음 고른 것만 남긴다. 없는 검색이나 없는 방송이면 {@code false}다. */
    boolean choose(java.util.UUID id, long broadcastId) {
        jdbc.sql(
                        """
                        UPDATE search_logs SET chosen_broadcast_id = :broadcast, chosen_at = now()
                        WHERE id = :id AND chosen_at IS NULL
                          AND EXISTS (SELECT 1 FROM broadcasts WHERE id = :broadcast)
                        """)
                .param("id", id)
                .param("broadcast", broadcastId)
                .update();
        return jdbc.sql(
                        """
                        SELECT EXISTS (SELECT 1 FROM search_logs WHERE id = :id)
                           AND EXISTS (SELECT 1 FROM broadcasts WHERE id = :broadcast)
                        """)
                .param("id", id)
                .param("broadcast", broadcastId)
                .query(Boolean.class)
                .single();
    }

    private String write(Record record) {
        try {
            return json.writeValueAsString(record);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
