package com.tcomuse.search;

import com.tcomuse.search.Word.Meaning;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 기업이 적은 상품 글에서 태그를 읽는다. 손님의 문장과 같은 사전으로 읽어, 추천한 태그는 검색에서도 통한다. */
@Component
public class ProductTextReader {

    // 한 줄에 여러 이야기를 적으므로 나눠 읽는다. "방수 아님, 가벼움"의 '아님'은 앞의 것만 뺀다.
    private static final Pattern CLAUSE_END = Pattern.compile("[,/\\n·]|\\.(?![0-9])");

    // "천연가죽이 아닙니다"처럼 손님은 잘 쓰지 않아 검색은 모르는 말이다. 권하지 않는 쪽이 잘못 권하는 것보다 낫다.
    private static final Pattern DENIAL = Pattern.compile("아닙|아니|아님|불가|못 ?[하쓰입]|안 ?[되돼됨]");

    private final SearchVocabulary vocabulary;
    private final JdbcClient jdbc;

    ProductTextReader(SearchVocabulary vocabulary, JdbcClient jdbc) {
        this.vocabulary = vocabulary;
        this.jdbc = jdbc;
    }

    /**
     * @param texts 이름, 소재처럼 칸마다 적은 글. 앞에 있는 글의 태그가 먼저 나온다
     * @return 태그와, 그 태그가 적혀 있던 부분
     */
    public Map<String, String> tagsIn(Collection<String> texts, Long kindId) {
        List<Word> all = vocabulary.all();
        Map<String, List<Word>> words = all.stream().collect(Collectors.groupingBy(Word::word));
        Function<Set<String>, List<Word>> dictionary =
                asked ->
                        asked.stream()
                                .flatMap(word -> words.getOrDefault(word, List.of()).stream())
                                .toList();
        Map<String, String> found = new LinkedHashMap<>();
        Set<String> denied = new HashSet<>();
        for (String clause : clauses(texts)) {
            Understood read = SentenceParser.parse(clause, dictionary);
            denied.addAll(read.not().tags());
            if (DENIAL.matcher(clause).find()) {
                denied.addAll(read.tags());
            }
            read.tags().forEach(tag -> found.putIfAbsent(tag, clause));
        }
        found.keySet().removeAll(denied);
        found.keySet().retainAll(tagsFor(domainOf(kindId), all));
        return found;
    }

    /** 이 종류의 상품에 달 수 있는 태그. 사전이 커져도 언어 모델에 보낼 글이 끝없이 길어지지 않게 자른다. */
    public List<String> tagsFor(Long kindId, int limit) {
        // 우리가 넣은 태그에는 같은 뜻의 말이 여럿 있고, 기업들이 써서 오른 태그는 말이 하나다.
        return jdbc.sql(
                        """
                        SELECT value FROM search_words
                        WHERE meaning = 'TAG' AND enabled
                          AND (domain IS NULL OR domain = (SELECT domain FROM product_kinds WHERE id = :kind))
                        GROUP BY value ORDER BY count(*) DESC, value LIMIT :limit
                        """)
                .param("kind", kindId, Types.BIGINT)
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    private static List<String> clauses(Collection<String> texts) {
        List<String> clauses = new ArrayList<>();
        for (String text : texts) {
            CLAUSE_END
                    .splitAsStream(text)
                    .map(String::strip)
                    .filter(clause -> !clause.isEmpty())
                    .forEach(clauses::add);
        }
        return clauses;
    }

    /** '저칼로리'는 식품에만 단다. 종류를 아직 고르지 않았으면 분야를 가리는 태그는 권하지 않는다. */
    private static Set<String> tagsFor(String domain, List<Word> words) {
        return words.stream()
                .filter(word -> word.meaning() == Meaning.TAG)
                .filter(word -> word.domain() == null || word.domain().equals(domain))
                .map(Word::value)
                .collect(Collectors.toSet());
    }

    /** 이름을 읽었더니 고른 종류가 아닌 다른 종류이면 그 종류의 이름. 뜻이 여럿이라 하나로 좁히지 못하면 비운다. */
    public Optional<String> otherKindIn(String name, Long kindId) {
        if (name == null || kindId == null) {
            return Optional.empty();
        }
        Understood read = SentenceParser.parse(name, vocabulary::find);
        List<Long> kinds = read.kinds().size() == 1 ? read.kinds() : read.likelyKinds();
        return kinds.size() != 1 || read.kinds().contains(kindId)
                ? Optional.empty()
                : nameOf(kinds.getFirst());
    }

    public Optional<String> nameOf(Long kindId) {
        return column("name", kindId);
    }

    private String domainOf(Long kindId) {
        return column("domain", kindId).orElse(null);
    }

    private Optional<String> column(String column, Long kindId) {
        return jdbc.sql("SELECT " + column + " FROM product_kinds WHERE id = :id")
                .param("id", kindId, Types.BIGINT)
                .query(String.class)
                .optional();
    }
}
