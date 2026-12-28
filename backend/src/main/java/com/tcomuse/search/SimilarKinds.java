package com.tcomuse.search;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 사전에 없는 말과 뜻이 비슷한 종류를 찾는다(docs/adr.md #181).
 *
 * <p>임베딩은 상품이 아니라 사전의 말마다 하나다. 비어 있거나 다른 모델의 것이면 1분마다 채운다. 새 말, 실패한 말, 모델을 바꾼 경우를 이 일 하나가 모두 맡는다.
 */
@Configuration
@EnableScheduling
class SimilarKinds {

    /** 풀어 쓴 말이 이보다 비슷하면 방송까지 크게 튼다. 2026-12-26에 말 50개로 고른 임시 값이다. */
    private static final double SURE = 0.75;

    /** 이보다 낮으면 비슷한 것이 없다고 한다. */
    private static final double POSSIBLE = 0.70;

    private static final double CLOSE_TO_BEST = 0.03;
    private static final int MOST_KINDS = 3;
    private static final int FILL_AT_ONCE = 32;

    private static final Logger log = LoggerFactory.getLogger(SimilarKinds.class);

    private final JdbcClient jdbc;
    private final AiEngine ai;
    private final AtomicBoolean filling = new AtomicBoolean();
    private volatile Loaded loaded = new Loaded("", List.of());

    SimilarKinds(JdbcClient jdbc, AiEngine ai) {
        this.jdbc = jdbc;
        this.ai = ai;
    }

    private record Loaded(String model, List<Entry> entries) {}

    private record Entry(String word, long kindId, String narrow, float[] vector) {}

    /**
     * @param kindIds 비슷하다고 볼 종류. 가장 비슷한 것도 기준에 못 미치면 비어 있다
     * @param narrow 가장 비슷한 말이 종류의 일부("딸기")이면 그 말. 아니면 {@code null}이다
     * @param sure 방송까지 크게 틀 만큼 비슷하다
     */
    record Similar(List<Long> kindIds, String narrow, double similarity, boolean sure) {}

    /** 비슷한 종류. ai-engine이 꺼져 있거나 늦으면 없는 것으로 보고 태그 검색만 한다. */
    Optional<Similar> find(String phrase) {
        Loaded now = loaded;
        if (phrase.isBlank() || now.entries().isEmpty()) {
            return Optional.empty();
        }
        AiEngine.Embeddings asked;
        try {
            asked = ai.embedForSearch(phrase);
        } catch (RuntimeException e) {
            // 손님이 쓴 말이 로그에 남지 않게 오류의 종류만 적는다.
            log.warn("뜻 비교를 건너뜀: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
        if (!asked.model().equals(now.model())) {
            return Optional.empty();
        }
        Map<Long, Double> best = new HashMap<>();
        double top = -1;
        Entry closest = now.entries().getFirst();
        for (Entry entry : now.entries()) {
            double similarity = dot(asked.vectors().getFirst(), entry.vector());
            best.merge(entry.kindId(), similarity, Math::max);
            if (similarity > top) {
                top = similarity;
                closest = entry;
            }
        }
        double floor = Math.max(POSSIBLE, top - CLOSE_TO_BEST);
        List<Long> kindIds =
                best.entrySet().stream()
                        .filter(kind -> kind.getValue() >= floor)
                        .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                        .limit(MOST_KINDS)
                        .map(Map.Entry::getKey)
                        .toList();
        return Optional.of(
                new Similar(
                        kindIds,
                        closest.narrow(),
                        top,
                        top >= SURE && isDescribed(phrase) && !isPartOf(closest.word(), phrase)));
    }

    /**
     * "차에서 자는 매트"처럼 풀어 쓴 말이다. 낱말 하나("스쿠터")나 명사만 이은 것("사진 촬영")은 뜻보다 글자가 닮은 종류("스케이트")와 비슷하다고 나온다.
     */
    private static boolean isDescribed(String phrase) {
        return phrase.contains("는 ");
    }

    /** 우리말은 찾는 것이 맨 뒤에 온다. "의자 커버"는 의자와 많이 비슷하지만 의자가 아니다. */
    private static boolean isPartOf(String word, String phrase) {
        String joined = phrase.replace(" ", "");
        return joined.contains(word) && !joined.endsWith(word);
    }

    @Scheduled(fixedDelay = 60_000)
    void refresh() {
        // 방송을 끝내는 일과 같은 줄에서 돌므로, 오래 걸리는 일은 따로 보내 그 일을 막지 않는다.
        if (ai.isOn() && filling.compareAndSet(false, true)) {
            Thread.startVirtualThread(() -> {
                try {
                    fillAndLoad();
                } catch (RuntimeException e) {
                    log.warn("임베딩을 채우지 못함. 1분 뒤 다시 한다: {}", e.toString());
                } finally {
                    filling.set(false);
                }
            });
        }
    }

    void fillAndLoad() {
        // 빈 요청으로 지금 모델의 이름을 묻는다. ai-engine은 이때 모델을 미리 연다.
        String model = ai.embedToFill(List.of()).model();
        int filled = 0;
        for (List<Missing> next = missing(model); !next.isEmpty(); next = missing(model)) {
            AiEngine.Embeddings made = ai.embedToFill(next.stream().map(Missing::word).toList());
            // 채우는 중에 모델이 바뀌면 같은 말을 끝없이 다시 만든다. 1분 뒤 새 이름으로 시작한다.
            if (!made.model().equals(model)) {
                return;
            }
            for (int i = 0; i < next.size(); i++) {
                jdbc.sql(
                                """
                                UPDATE search_words SET embedding = :embedding, embedding_model = :model
                                WHERE id = :id
                                """)
                        .param("embedding", made.vectors().get(i))
                        .param("model", made.model())
                        .param("id", next.get(i).id())
                        .update();
            }
            filled += next.size();
        }
        Integer usable =
                jdbc.sql("SELECT count(*) FROM search_words WHERE meaning = 'KIND' AND enabled")
                        .query(Integer.class)
                        .single();
        if (filled > 0 || !model.equals(loaded.model()) || usable != loaded.entries().size()) {
            loaded = new Loaded(model, load(model));
            log.info("종류의 임베딩 {}개를 읽음 (새로 만든 것 {}개)", loaded.entries().size(), filled);
        }
    }

    private record Missing(long id, String word) {}

    private List<Missing> missing(String model) {
        return jdbc.sql(
                        """
                        SELECT id, word FROM search_words
                        WHERE meaning = 'KIND' AND enabled AND embedding_model IS DISTINCT FROM :model
                        ORDER BY id LIMIT :limit
                        """)
                .param("model", model)
                .param("limit", FILL_AT_ONCE)
                .query(Missing.class)
                .list();
    }

    private List<Entry> load(String model) {
        return jdbc.sql(
                        """
                        SELECT word, kind_id, value, embedding FROM search_words
                        WHERE meaning = 'KIND' AND enabled AND embedding_model = :model
                        """)
                .param("model", model)
                .query((row, number) -> {
                    Float[] numbers = (Float[]) row.getArray("embedding").getArray();
                    float[] vector = new float[numbers.length];
                    for (int i = 0; i < vector.length; i++) {
                        vector[i] = numbers[i];
                    }
                    return new Entry(
                            row.getString("word"),
                            row.getLong("kind_id"),
                            row.getString("value"),
                            vector);
                })
                .list();
    }

    // ai-engine이 길이를 1로 맞춰 주므로 곱해서 더하면 그대로 유사도다.
    private static double dot(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }
}
