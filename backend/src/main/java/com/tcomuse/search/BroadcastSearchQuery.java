package com.tcomuse.search;

import com.tcomuse.broadcast.BroadcastStatus;
import com.tcomuse.search.ProductSearchQuery.Conditions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 손님의 말에 맞는 방송을 방송 중, 시작 전, 끝난 것 모두에서 찾는다(R-109). */
@Repository
class BroadcastSearchQuery {

    /** 상태마다 주는 수. 임시다. */
    static final int EACH = 12;

    private final JdbcClient jdbc;
    private final AnswerWords answers;

    BroadcastSearchQuery(JdbcClient jdbc, AnswerWords answers) {
        this.jdbc = jdbc;
        this.answers = answers;
    }

    /**
     * 방송 중, 시작 전, 끝난 것의 차례로. 같은 상태에서는 최근 것이 앞에 온다.
     *
     * <p>켜지 않은 방송은 만든 지 7일(임시)이 지나면 잊은 것으로 보고 뺀다. 상품이 없는 방송은 무엇을 파는지 알 수 없어 뺀다. 운영자가 끝낸 방송은 다시 보여
     * 주지 않는다.
     *
     * <p>"민준 쇼호스트"나 "ha.neul_kim"처럼 빈칸과 부호가 든 이름과 제목도 찾게, 양쪽 모두 글자와 숫자만 남겨 견준다.
     *
     * @param wanted 찾는 상품. 상품으로 찾을 말이 아니면 {@code null}이고, 제목과 쇼호스트의 이름만 본다
     * @param allergens 먹으면 안 되는 재료. {@code wanted}가 {@code null}이어도 그 재료가 적힌 상품은 빼고, 남는 상품이 없는 방송도
     *     뺀다
     */
    List<FoundBroadcast> find(Understood wanted, List<Allergen> allergens, Said said) {
        Map<String, Object> params = new HashMap<>();
        String ofProduct = "FALSE";
        if (wanted != null) {
            Conditions conditions = new Conditions(wanted, answers);
            params.putAll(conditions.params);
            ofProduct = conditions.where + " AND " + conditions.fits;
        }
        String allowed = allergens.isEmpty() ? "TRUE" : Conditions.without(allergens, params);
        String written =
                SentenceParser.tidy(said.joined()).replaceAll("[^0-9a-z가-힣]+", " ").strip();
        params.put("written", written);
        params.put("words", List.of(written.split(" ")));
        params.put("each", EACH);
        return jdbc.sql(
                        """
                        WITH shown AS MATERIALIZED (
                            SELECT b.id, b.title, b.status, b.host_id, host.nickname,
                                   COALESCE(b.ended_at, b.started_at, b.created_at) AS at,
                                   (length(:written) > 1
                                        AND strpos(replace(tidy.title, ' ', ''), replace(:written, ' ', '')) > 0)
                                       OR strpos(' ' || :written || ' ', ' ' || tidy.host || ' ') > 0
                                       OR replace(tidy.host, ' ', '') IN (:words) AS named
                            FROM broadcasts b JOIN members host ON host.id = b.host_id
                            CROSS JOIN LATERAL (
                                SELECT regexp_replace(lower(normalize(b.title, NFKC)), '[^0-9a-z가-힣]+', ' ', 'g') AS title,
                                       btrim(regexp_replace(lower(host.nickname), '[^0-9a-z가-힣]+', ' ', 'g')) AS host) tidy
                            WHERE b.status = 'LIVE'
                               OR (b.status = 'SCHEDULED' AND b.created_at > now() - INTERVAL '7 days')
                               OR (b.status = 'ENDED' AND b.end_reason <> 'OPERATOR'
                                   AND b.replay_deleted_at IS NULL)),
                        each AS (
                            SELECT s.*, p.name, p.image_url, p.price, bp.position, (%s) IS TRUE AS fits
                            FROM shown s
                            JOIN broadcast_products bp ON bp.broadcast_id = s.id
                            JOIN products p ON p.id = bp.product_id
                            WHERE %s),
                        found AS (
                            SELECT DISTINCT ON (id) * FROM each WHERE fits OR named
                            ORDER BY id, fits DESC, position),
                        ranked AS (
                            SELECT found.*, row_number() OVER (
                                PARTITION BY status ORDER BY at DESC, id DESC) AS number
                            FROM found)
                        SELECT * FROM ranked WHERE number <= :each
                        ORDER BY array_position(ARRAY['LIVE', 'SCHEDULED', 'ENDED'], status::text), number
                        """
                                .formatted(ofProduct, allowed))
                .params(params)
                .query((row, number) ->
                        new FoundBroadcast(
                                row.getLong("id"),
                                row.getString("title"),
                                BroadcastStatus.valueOf(row.getString("status")),
                                row.getLong("host_id"),
                                row.getString("nickname"),
                                new FoundBroadcast.Product(
                                        row.getString("name"),
                                        row.getString("image_url"),
                                        row.getInt("price"))))
                .list();
    }
}
