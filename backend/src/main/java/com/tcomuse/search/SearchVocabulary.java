package com.tcomuse.search;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.search.Understood.ColorWords;
import com.tcomuse.search.Understood.TagWords;
import com.tcomuse.search.Word.Meaning;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 검색 사전. 손님의 말을 찾고, 기업이 상품에 단 태그를 사전의 말로 맞춘다. */
@Component
public class SearchVocabulary {

    /** 이만큼의 기업이 같은 태그를 쓰면 사전에 올린다. 한 기업이 지어낸 말로 남의 검색을 바꾸지 못하게 한다. */
    private static final int COMPANIES_TO_LEARN = 3;

    private static final Set<String> MATERIALS = Set.of("가죽", "면", "울");

    /** 상품 이름에서는 다른 뜻일 때가 많다. "아이 세럼"은 눈가에 바르는 것이고 "할머니 만두"는 상표다(docs/adr.md #235). */
    private static final Set<String> AMBIGUOUS_IN_NAME =
            Set.of("아이", "엄마", "아빠", "어머니", "아버지", "할머니", "할아버지");

    /** 손님의 문장에서 나눠 읽으려고 꺼 둔 말. 상품 이름에 있으면 그 태그가 맞다(docs/adr.md #228). */
    private static final String SPLIT_IN_SENTENCE = "부모님선물";

    /** 침대, 샴푸처럼 다른 분야의 종류에도 이 분야의 상품이 많다. 이름의 "강아지"를 종류와 상관없이 믿는다(docs/adr.md #235). */
    private static final String PETS = "반려동물";

    private static final int LONGEST_TAG = 20;

    /** 많이 다는 태그를 셀 상품 수. 종류마다 상품이 수만 개여도 빠르고, 철이 지난 태그는 저절로 밀려난다. */
    private static final int RECENT_PRODUCTS = 2_000;

    /**
     * 켜 둔 말. 뜻이 여럿인 태그의 말은 좁은 쪽만 읽는다. "적축 키보드"는 '적축'만 찾고, "기계식 키보드"는 적축도 맞는다.
     *
     * <p>한 태그의 말이 모두 다른 태그에도 들어 있으면 그쪽이 더 좁다. "졸업선물"의 '졸업'과 '선물용'은 서로 품지 않아 둘 다 남는다.
     */
    private static final String ENABLED_WORDS =
            """
            WITH same AS (
                SELECT value, array_agg(DISTINCT word) AS words FROM search_words
                WHERE meaning = 'TAG' GROUP BY value)
            SELECT word, meaning, kind_id, value, domain FROM search_words said
            WHERE enabled AND NOT EXISTS (
                SELECT 1 FROM search_words narrow
                JOIN same small ON small.value = narrow.value
                JOIN same big ON big.value = said.value
                WHERE said.meaning = 'TAG' AND narrow.meaning = 'TAG' AND narrow.enabled
                  AND narrow.word = said.word AND narrow.value <> said.value
                  AND (narrow.domain IS NULL OR narrow.domain = said.domain)
                  AND small.words <@ big.words
                  AND cardinality(small.words) < cardinality(big.words))
            """;

    private final JdbcClient jdbc;

    SearchVocabulary(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 상품을 올릴 때 고르는 목록. */
    public record Choices(List<Kind> kinds, List<String> colors) {

        /** words는 손님이 이 종류를 찾을 때 쓰는 말. 기업도 "딸기"를 적어 '과일'을 찾는다. */
        public record Kind(long id, String domain, String name, List<String> words) {}
    }

    public Choices choices() {
        return new Choices(
                jdbc.sql(
                                """
                                SELECT k.id, k.domain, k.name,
                                       ARRAY(SELECT w.word FROM search_words w
                                             WHERE w.kind_id = k.id AND w.enabled ORDER BY w.word) AS words
                                FROM product_kinds k ORDER BY k.domain, k.name
                                """)
                        .query((row, index) ->
                                new Choices.Kind(
                                        row.getLong("id"),
                                        row.getString("domain"),
                                        row.getString("name"),
                                        List.of((String[]) row.getArray("words").getArray())))
                        .list(),
                jdbc.sql(
                                """
                                SELECT DISTINCT value FROM search_words
                                WHERE meaning = 'COLOR' AND enabled ORDER BY value
                                """)
                        .query(String.class)
                        .list());
    }

    /** 목록에 없는 종류면 막는다. 고르지 않은 것({@code null})은 괜찮다. */
    public void requireKind(Long kindId) {
        boolean kindExists =
                kindId == null
                        || jdbc.sql("SELECT EXISTS (SELECT 1 FROM product_kinds WHERE id = :id)")
                                .param("id", kindId)
                                .query(Boolean.class)
                                .single();
        if (!kindExists) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "종류는 목록에서 골라 주세요.");
        }
    }

    /**
     * 기업이 적은 색 이름을 손님이 찾는 색으로 바꾼다. "차콜"은 회색, "블랙/화이트"는 검은색과 흰색이다.
     *
     * <p>사전에 없는 이름은 끝에 있는 색으로 읽는다. "다크네이비"는 남색이다. 그래도 색이 없으면 빠진다.
     */
    public List<String> colorsIn(Collection<String> names) {
        String[] written =
                names.stream()
                        .flatMap(name -> Stream.of(SentenceParser.tidy(name).split(" ")))
                        .distinct()
                        .toArray(String[]::new);
        // 사전에는 "크림색"처럼 색을 붙여야 색이 되는 말이 있다. "밝은색"은 은색이 아니다.
        return jdbc.sql(
                        """
                        SELECT DISTINCT color.value
                        FROM unnest(:written::text[]) AS written (name)
                        CROSS JOIN LATERAL (
                            SELECT value FROM search_words
                            WHERE meaning = 'COLOR' AND enabled
                              AND (word IN (name, name || '색')
                                   OR length(word) > 1 AND word <> '은색' AND name LIKE '%' || word
                                   OR length(word) > 2 AND name || '색' LIKE '%' || word)
                            ORDER BY length(word) DESC, value
                            LIMIT 1) AS color
                        ORDER BY color.value
                        """)
                .param("written", written)
                .query(String.class)
                .list();
    }

    /**
     * 상품에 저장할 태그. 띄어쓰기와 기호를 없애고 영문을 소문자로 바꿀 뿐 다른 말로 고치지 않는다. 같은 뜻의 말은 찾을 때 함께 본다(docs/adr.md #276).
     */
    public List<String> tidyTags(Collection<String> written) {
        List<String> tidied =
                written.stream()
                        .map(tag -> SentenceParser.tidy(tag).replaceAll("\\s", ""))
                        .filter(tag -> !tag.isEmpty())
                        .distinct()
                        .toList();
        if (tidied.stream().anyMatch(tag -> tag.length() > LONGEST_TAG)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "태그는 20자까지 쓸 수 있습니다.");
        }
        return tidied;
    }

    /** 태그를 사전의 말로 읽는다. "오피스룩"은 "출근용"이고 "졸업선물"은 "졸업"이면서 "선물용"이다. 사전에 없는 태그는 적은 그대로다. */
    public List<String> canonicalTags(Collection<String> written) {
        List<String> tidied = tidyTags(written);
        Map<String, List<String>> known =
                find(Set.copyOf(tidied)).stream()
                        .filter(word -> word.meaning() == Meaning.TAG)
                        .collect(
                                Collectors.groupingBy(
                                        Word::word,
                                        Collectors.mapping(Word::value, Collectors.toList())));
        return tidied.stream()
                .flatMap(tag -> known.getOrDefault(tag, List.of(tag)).stream())
                .distinct()
                .toList();
    }

    /** 여러 기업이 쓰는 새 태그를 사전에 올린다. 올리기 전에는 띄어 쓴 그대로 쳤을 때만 찾는다. */
    public void learn(Collection<String> tags) {
        for (String tag : tags) {
            // 한 글자는 다른 말의 일부일 때가 많아 사전에 두면 엉뚱하게 잘린다.
            if (tag.length() < 2) {
                continue;
            }
            jdbc.sql(
                            """
                            INSERT INTO search_words (word, meaning, value)
                            SELECT :tag, 'TAG', :tag
                            WHERE NOT EXISTS (SELECT 1 FROM search_words WHERE word = :tag)
                              AND (SELECT count(*) FROM (
                                    SELECT DISTINCT company_id FROM published_products
                                    WHERE tags @> ARRAY[:tag]::text[] LIMIT :companies) AS users
                                  ) >= :companies
                            ON CONFLICT DO NOTHING
                            """)
                    .param("tag", tag)
                    .param("companies", COMPANIES_TO_LEARN)
                    .update();
        }
    }

    /**
     * 이 종류에 요즘 많이 다는 태그. 쓰는 기업이 많은 것부터이고, 같은 뜻의 말은 묶어서 센다.
     *
     * <p>사전에 있는 태그만 준다. 한 기업이 지어낸 말이나 운영자가 끈 말을 다른 기업에게 권하지 않는다. 몇 개만 쓸지는 받는 쪽이 뺄 것을 다 뺀 뒤에 정한다.
     */
    public List<String> popularTags(long kindId) {
        return jdbc.sql(
                        """
                        SELECT w.value
                        FROM (SELECT id, company_id, tags FROM published_products
                              WHERE kind_id = :kindId ORDER BY id DESC LIMIT :recent) AS p
                        CROSS JOIN unnest(p.tags) AS written (tag)
                        JOIN search_words w ON w.word = written.tag AND w.meaning = 'TAG'
                        WHERE (w.enabled OR w.word = :split)
                          AND (w.domain IS NULL
                               OR w.domain = (SELECT k.domain FROM product_kinds k WHERE k.id = :kindId))
                        GROUP BY w.value
                        ORDER BY count(DISTINCT p.company_id) DESC, count(DISTINCT p.id) DESC, w.value
                        """)
                .param("kindId", kindId)
                .param("recent", RECENT_PRODUCTS)
                .param("split", SPLIT_IN_SENTENCE)
                .query(String.class)
                .list();
    }

    /** 권해도 되는 태그의 이름. 뜻이 같은 말이 켜져 있어도 이름을 껐으면 뺀다. */
    public Set<String> tagNames() {
        return Set.copyOf(
                jdbc.sql(
                                """
                                SELECT word FROM search_words
                                WHERE meaning = 'TAG' AND word = value AND (enabled OR word = :split)
                                """)
                        .param("split", SPLIT_IN_SENTENCE)
                        .query(String.class)
                        .list());
    }

    /** 켜 둔 말 모두. 긴 글을 여러 번 나눠 읽을 때 한 번만 가져오려고 쓴다. */
    List<Word> all() {
        return jdbc.sql(ENABLED_WORDS).query(Word.class).list();
    }

    /** 사전에 있는 줄. 끈 말은 나오지 않는다. */
    List<Word> find(Set<String> words) {
        if (words.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(ENABLED_WORDS + "AND word = ANY (ARRAY[:words]::text[])")
                .param("words", words)
                .query(Word.class)
                .list();
    }

    /**
     * 종류의 일부를 가리키는 말과 뜻이 같은 말들. 앞에 대표하는 말이 온다.
     *
     * <p>"롱코트"에는 종류의 말을 띄운 "롱 코트"도 준다. 이름이 "롱 울 코트"처럼 떨어져 있을 때 쓴다. "아이 크림"은 "아이 보습 크림"과 다른 것이라 이름에서
     * 믿지 않는 말은 띄우지 않는다.
     */
    List<String> sameNarrow(String value) {
        return jdbc.sql(
                        """
                        WITH same AS (
                            SELECT word, kind_id FROM search_words
                            WHERE meaning = 'KIND' AND value = :value AND enabled)
                        SELECT word, word = :value AS first FROM same
                        UNION
                        SELECT left(same.word, -length(whole.word)) || ' ' || whole.word, FALSE
                        FROM same JOIN search_words whole
                            ON whole.kind_id = same.kind_id AND whole.meaning = 'KIND'
                            AND whole.value IS NULL AND whole.enabled
                            AND same.word LIKE '_%' || whole.word
                        WHERE left(same.word, -length(whole.word)) NOT IN (:unsure)
                        ORDER BY first DESC, word
                        """)
                .param("value", value)
                .param(
                        "unsure",
                        Stream.concat(MATERIALS.stream(), AMBIGUOUS_IN_NAME.stream()).toList())
                .query((row, number) -> row.getString("word"))
                .list();
    }

    /** 가리키는 종류가 똑같은 말들. 앞에 손님이 쓴 말이 온다. "랩톱"은 "노트북"과 같고, "신발"은 "슈즈"와 같지만 "운동화"와는 다르다. */
    List<String> sameKind(String word) {
        return jdbc.sql(
                        """
                        WITH said AS (
                            SELECT kind_id, value FROM search_words
                            WHERE word = :word AND meaning = 'KIND' AND enabled)
                        SELECT same.word, same.word = :word AS first
                        FROM search_words same LEFT JOIN said
                            ON said.kind_id = same.kind_id AND said.value IS NOT DISTINCT FROM same.value
                        WHERE same.meaning = 'KIND' AND same.enabled
                        GROUP BY same.word
                        HAVING count(*) = count(said.kind_id) AND count(*) = (SELECT count(*) FROM said)
                        ORDER BY first DESC, word
                        """)
                .param("word", word)
                .query((row, number) -> row.getString("word"))
                .list();
    }

    /**
     * 이 말들을 품었지만 다른 종류인 말들. "셔츠"의 "티셔츠", "노트"의 "노트북"이다. 긴 말이 앞에 온다.
     *
     * @param kinds 찾는 종류. "니트 원피스"를 찾을 때 "니트원피스"는 헷갈리는 말이 아니라 찾는 것이라 뺀다
     */
    List<String> longerKinds(List<String> words, List<Long> kinds) {
        if (words.isEmpty() || kinds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(
                        """
                        SELECT longer.word FROM search_words longer
                        WHERE longer.meaning = 'KIND' AND longer.enabled
                          AND longer.kind_id NOT IN (:kinds)
                          AND EXISTS (SELECT 1 FROM unnest(ARRAY[:words]::text[]) AS short (word)
                                      WHERE strpos(longer.word, short.word) > 0)
                          AND NOT EXISTS (SELECT 1 FROM search_words said
                                          WHERE said.word IN (:words) AND said.meaning = 'KIND' AND said.enabled
                                            AND said.kind_id = longer.kind_id
                                            AND (said.value IS NULL OR said.value = longer.value))
                        GROUP BY longer.word
                        ORDER BY length(longer.word) DESC, longer.word
                        """)
                .param("words", words)
                .param("kinds", kinds)
                .query(String.class)
                .list();
    }

    /**
     * 태그마다 같은 뜻의 말들. '휴대용'의 "휴대용", "포터블"이다.
     *
     * <p>기업이 태그로 단 말은 모두 믿고, 이름에 적힌 말은 가려서 믿는다. 소재는 뺀다. 이름에 "가죽"이 있어도 "인조 가죽"이거나 "가죽 느낌"일 때가 많다.
     * 분야가 있는 태그는 그 분야의 종류를 찾을 때만 뜻이 같은 말까지 믿는다. "건조한"은 화장품에서는 '수분'이지만 "건조한 딸기"는 아니다. 반려동물만 종류를 가리지
     * 않는다.
     *
     * @param kinds 찾는 종류. 모르면 비어 있고, 어느 분야든 태그로 단 말은 믿는다
     */
    Map<String, TagWords> tagWords(Collection<String> tags, Collection<Long> kinds) {
        if (tags.isEmpty()) {
            return Map.of();
        }
        Map<String, TagWords> words = new HashMap<>();
        tags.forEach(tag -> words.put(tag, TagWords.only(tag)));
        jdbc.sql(
                        """
                        SELECT word, value,
                               enabled AND (same_domain OR :anyKind) AS on_tag,
                               value NOT IN (:materials) AND word NOT IN (:ambiguous)
                               AND (enabled OR word = :split) AND same_domain AS in_name
                        FROM search_words
                        CROSS JOIN LATERAL (VALUES (
                            word = value OR domain IS NULL OR domain = :pets
                            OR domain IN (SELECT k.domain FROM product_kinds k
                                          WHERE k.id = ANY (ARRAY[:kinds]::bigint[])))) AS near (same_domain)
                        WHERE meaning = 'TAG' AND value IN (:tags)
                        ORDER BY word = value DESC, length(word) DESC, word
                        """)
                .param("materials", MATERIALS)
                .param("ambiguous", AMBIGUOUS_IN_NAME)
                .param("split", SPLIT_IN_SENTENCE)
                .param("pets", PETS)
                .param("kinds", kinds)
                .param("anyKind", kinds.isEmpty())
                .param("tags", tags)
                .query(row -> {
                    String word = row.getString("word");
                    TagWords same = words.get(row.getString("value"));
                    if (row.getBoolean("on_tag")) {
                        same.onTag().add(word);
                    }
                    if (row.getBoolean("in_name")) {
                        same.inName().add(word);
                    }
                });
        return words;
    }

    /**
     * 기업이 옵션에 적은 색("다크차콜")이 이 색들인지 보는 말. 읽는 규칙은 {@link #colorsIn}과 같다.
     *
     * <p>"네이비블루"는 "블루"로 끝나도 남색이다. 파란색을 찾으면 "%네이비블루"가 {@link ColorWords#others}에 든다.
     */
    ColorWords colorWords(Collection<String> colors) {
        if (colors.isEmpty()) {
            return ColorWords.NONE;
        }
        List<String> words = new ArrayList<>();
        List<String> others = new ArrayList<>();
        jdbc.sql(
                        """
                        WITH names AS (
                            SELECT name, value IN (:colors) AS wanted, length(name) = 1 OR name = '은색' AS whole
                            FROM search_words
                            -- 기업은 "크림색"을 "크림", "금색"을 "금"이라고도 적는다.
                            CROSS JOIN LATERAL (VALUES (word), (regexp_replace(word, '색$', ''))) AS written (name)
                            WHERE meaning = 'COLOR' AND enabled)
                        SELECT DISTINCT wanted, CASE WHEN whole THEN name ELSE '%' || name END AS pattern
                        FROM names
                        WHERE wanted OR EXISTS (
                            SELECT 1 FROM names AS mine
                            WHERE mine.wanted AND NOT mine.whole AND names.name LIKE '%_' || mine.name)
                        """)
                .param("colors", colors)
                .query(row -> {
                    (row.getBoolean("wanted") ? words : others).add(row.getString("pattern"));
                });
        return new ColorWords(words, others);
    }

    List<String> kindNames(Collection<Long> kinds) {
        if (kinds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT name FROM product_kinds WHERE id IN (:kinds) ORDER BY id")
                .param("kinds", kinds)
                .query(String.class)
                .list();
    }

    /** 이 종류의 상품이 하나라도 이 크기로 나눠 파는지. */
    boolean hasSize(Collection<Long> kinds, Collection<String> sizes) {
        return jdbc.sql(
                        """
                        SELECT EXISTS (
                            SELECT 1 FROM published_products p JOIN product_options o ON o.product_id = p.id
                            WHERE p.kind_id IN (:kinds) AND %s IN (:sizes))
                        """
                                .formatted(Sizes.OF_OPTION))
                .param("kinds", kinds)
                .param("sizes", sizes)
                .query(Boolean.class)
                .single();
    }

    /**
     * 어떤 상품의 이름이나 태그에 그대로 있는 말만 남긴다. 사전에서 끈 말은 뺀다. 사전에 있어도 다른 분야에서만 쓰는 뜻이면 여기로 온다.
     *
     * @param kinds 찾는 종류. 비어 있지 않으면 그 종류의 상품만 본다. "생활"이 텐트의 이름에만 있으면 "생활 패딩"의 "생활"은 모르는 말이다
     * @param kindWords 그 종류를 가리킨 말. 종류를 고르지 않은 상품은 이름에 이 말이 있어야 그 종류로 본다
     */
    List<String> usedByProducts(List<String> words, List<Long> kinds, List<String> kindWords) {
        if (words.isEmpty()) {
            return List.of();
        }
        // 이름과 태그를 OR로 한 번에 물으면 DB가 금방 나올 것으로 보고 50만 개를 앞에서부터 훑는다. 나눠 물으면 색인을 쓴다.
        return jdbc.sql(
                        """
                        SELECT asked.word FROM unnest(ARRAY[:words]::text[]) WITH ORDINALITY AS asked (word, place)
                        WHERE CASE
                            WHEN (SELECT bool_and(NOT w.enabled) FROM search_words w WHERE w.word = asked.word) THEN FALSE
                            ELSE EXISTS (
                                SELECT 1 FROM published_products p WHERE p.name_words @> ARRAY[asked.word] AND %1$s
                                UNION ALL
                                SELECT 1 FROM published_products p WHERE p.tags @> ARRAY[asked.word] AND %1$s)
                            END
                        ORDER BY asked.place
                        """
                                .formatted(kinds.isEmpty() ? "TRUE" : ProductSearchQuery.OF_KINDS))
                .param("words", words)
                .param("kinds", kinds)
                .param("kindWords", kindWords)
                .param("kindWord", String.join("", kindWords))
                .query(String.class)
                .list();
    }

    /** 기업이 태그로 단 말만 남긴다. */
    List<String> usedAsTags(List<String> words) {
        return words.isEmpty()
                ? List.of()
                : jdbc.sql(
                                """
                                SELECT asked.word FROM unnest(ARRAY[:words]::text[]) WITH ORDINALITY AS asked (word, place)
                                WHERE EXISTS (SELECT 1 FROM published_products p WHERE p.tags @> ARRAY[asked.word])
                                ORDER BY asked.place
                                """)
                        .param("words", words)
                        .query(String.class)
                        .list();
    }
}
