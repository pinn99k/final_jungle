package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Finding;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 대본을 쓰기 전에 보는 요즘 숫자(#322). 사람들이 이 서비스에서 찾고 산 것만 센다. AI가 숫자를 지어내지 않게 말까지 여기서 만든다. */
@Repository
class AiTrendQuery {

    /** 임시. 몇 사람의 일이 요즘 흐름처럼 보이지 않게, 이보다 적으면 말하지 않는다. */
    static final int ENOUGH = 10;

    /** 임시. 상품이 많아도 가장 많이 찾거나 산 것만 이만큼 말한다. */
    private static final int MOST = 3;

    /** 임시. 앞의 같은 기간과 견준다. */
    private static final Duration SEARCHED = Duration.ofDays(7);

    /** 임시. */
    private static final Duration BOUGHT = Duration.ofDays(30);

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("M월 d일").withZone(ZoneId.of("Asia/Seoul"));

    private record Searched(long kindId, String kind, int count, int before) {}

    private final JdbcClient jdbc;

    AiTrendQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Finding> find(List<Long> productIds, Instant now) {
        List<Finding> findings = new ArrayList<>();
        Instant searchedSince = now.minus(SEARCHED);
        for (Searched each : findSearched(productIds, searchedSince, now)) {
            String say =
                    "%s 검색이 %d일 동안 %d번 있었어요. 그 앞 %d일은 %d번이에요."
                            .formatted(
                                    each.kind(),
                                    SEARCHED.toDays(),
                                    each.count(),
                                    SEARCHED.toDays(),
                                    each.before());
            List<String> words = findWords(each.kindId(), searchedSince, now);
            if (!words.isEmpty()) {
                say += " 함께 많이 찾은 말: " + String.join(", ", words);
            }
            findings.add(new Finding(say, source("검색", searchedSince, now), null));
        }
        findings.addAll(findBought(productIds, now));
        return findings;
    }

    /** 그 종류만 찾은 것을 센다. "신발"처럼 여러 종류를 함께 찾은 것까지 세면 종류마다 부풀려진다. */
    private List<Searched> findSearched(List<Long> productIds, Instant since, Instant now) {
        return jdbc.sql(
                        """
                        SELECT k.id, k.name,
                               count(*) FILTER (WHERE s.searched_at >= :since) AS lately,
                               count(*) FILTER (WHERE s.searched_at < :since) AS earlier
                        FROM search_logs s
                        JOIN product_kinds k
                            ON s.understood #> '{understood,kinds}' = jsonb_build_array(k.id)
                        WHERE s.searched_at >= :before AND s.searched_at < :now
                          AND k.id IN (SELECT kind_id FROM products WHERE id IN (:products))
                        GROUP BY k.id, k.name
                        HAVING count(*) FILTER (WHERE s.searched_at >= :since) >= :enough
                        ORDER BY lately DESC, k.id LIMIT :most
                        """)
                .param("since", at(since))
                .param("before", at(since.minus(SEARCHED)))
                .param("now", at(now))
                .param("products", productIds)
                .param("enough", ENOUGH)
                .param("most", MOST)
                .query((rs, row) ->
                        new Searched(
                                rs.getLong("id"),
                                rs.getString("name"),
                                rs.getInt("lately"),
                                rs.getInt("earlier")))
                .list();
    }

    /** 사전에 있는 색과 태그만 센다. 손님이 적은 문장에는 이름이나 전화번호가 있을 수 있어 옮기지 않는다. */
    private List<String> findWords(long kindId, Instant since, Instant now) {
        return jdbc.sql(
                        """
                        SELECT word
                        FROM search_logs s
                        CROSS JOIN LATERAL jsonb_array_elements_text(
                            (s.understood #> '{understood,colors}')
                                || (s.understood #> '{understood,tags}')) AS word
                        WHERE s.searched_at >= :since AND s.searched_at < :now
                          AND s.understood #> '{understood,kinds}'
                              = jsonb_build_array(CAST(:kind AS bigint))
                        GROUP BY word HAVING count(*) >= :enough
                        ORDER BY count(*) DESC, word LIMIT :most
                        """)
                .param("since", at(since))
                .param("now", at(now))
                .param("kind", kindId)
                .param("enough", ENOUGH)
                .param("most", MOST)
                .query(String.class)
                .list();
    }

    /** 한 사람이 여러 개 산 것은 한 명으로 센다. */
    private List<Finding> findBought(List<Long> productIds, Instant now) {
        Instant since = now.minus(BOUGHT);
        return jdbc.sql(
                        """
                        SELECT p.name, count(DISTINCT o.buyer_id) AS buyers
                        FROM orders o
                        JOIN order_items i ON i.order_id = o.id
                        JOIN product_options opt ON opt.id = i.option_id
                        JOIN products p ON p.id = opt.product_id
                        WHERE p.id IN (:products) AND o.ordered_at >= :since AND o.ordered_at < :now
                        GROUP BY p.id, p.name HAVING count(DISTINCT o.buyer_id) >= :enough
                        ORDER BY buyers DESC, p.id LIMIT :most
                        """)
                .param("products", productIds)
                .param("since", at(since))
                .param("now", at(now))
                .param("enough", ENOUGH)
                .param("most", MOST)
                .query((rs, row) ->
                        new Finding(
                                "%s, %d일 동안 %d명이 샀어요."
                                        .formatted(
                                                rs.getString("name"),
                                                BOUGHT.toDays(),
                                                rs.getInt("buyers")),
                                source("구매", since, now),
                                null))
                .list();
    }

    private static String source(String what, Instant since, Instant now) {
        return "SALGU %s, %s~%s".formatted(what, DAY.format(since), DAY.format(now));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
