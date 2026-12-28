package com.tcomuse.search;

import com.tcomuse.search.Word.Meaning;
import java.sql.Types;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 기업이 적은 상품 글에서 태그를 읽는다. 손님의 문장과 같은 사전으로 읽어, 추천한 태그는 검색에서도 통한다. */
@Component
public class ProductTextReader {

    private static final Set<String> PETS = Set.of("강아지용", "고양이용");

    private final SearchVocabulary vocabulary;
    private final JdbcClient jdbc;

    ProductTextReader(SearchVocabulary vocabulary, JdbcClient jdbc) {
        this.vocabulary = vocabulary;
        this.jdbc = jdbc;
    }

    /**
     * 글에 적힌 태그와, 그 태그가 적혀 있던 부분. 글에 나온 순서다. "겨울용 아님"처럼 아니라고 적은 태그는 뺀다.
     *
     * @param texts 이름, 소재처럼 칸마다 적은 글. 앞에 있는 글의 태그가 먼저 나온다
     */
    public Map<String, String> tagsIn(Collection<String> texts, Long kindId) {
        Map<String, List<Word>> words =
                wordsFor(domainOf(kindId)).collect(Collectors.groupingBy(Word::word));
        Function<Set<String>, List<Word>> dictionary =
                asked ->
                        asked.stream()
                                .flatMap(word -> words.getOrDefault(word, List.of()).stream())
                                .toList();
        Map<String, String> found = new LinkedHashMap<>();
        Set<String> denied = new HashSet<>();
        for (String text : texts) {
            for (ProductClause clause : ProductClause.split(text, words.keySet())) {
                Understood claimed = SentenceParser.parse(clause.claimed(), dictionary);
                claimed.tags().forEach(tag -> found.putIfAbsent(tag, clause.text()));
                denied.addAll(claimed.not().tags());
                denied.addAll(tagsAnywhere(clause.denied(), dictionary, words));
            }
        }
        found.keySet().removeAll(denied);
        return found;
    }

    /** "방수되지 않아요"의 '방수되지'처럼 모르는 글자가 붙은 말도 읽는다. 추천하지 않을 것이라 넉넉히 잡아도 된다. */
    private static Set<String> tagsAnywhere(
            String text,
            Function<Set<String>, List<Word>> dictionary,
            Map<String, List<Word>> words) {
        Understood read = SentenceParser.parse(text, dictionary);
        Set<String> tags = new HashSet<>(read.tags());
        tags.addAll(read.not().tags());
        for (String token : SentenceParser.tidy(text).split(" ")) {
            for (int end = 2; end <= token.length(); end++) {
                words.getOrDefault(token.substring(0, end), List.of()).stream()
                        .filter(word -> word.meaning() == Meaning.TAG)
                        .map(Word::value)
                        .forEach(tags::add);
            }
        }
        return tags;
    }

    /**
     * 이 분야의 상품 글을 읽을 사전. '저칼로리'는 식품에만 단다. 종류를 아직 고르지 않았으면 분야를 가리는 태그는 권하지 않는다.
     *
     * <p>고른 태그에서는 분야를 지운다. "세탁기에 돌려도 되는 이불"의 세탁기를 찾는 종류로 보고 이불의 태그를 버리지 않게 한다.
     */
    private Stream<Word> wordsFor(String domain) {
        return vocabulary.all().stream()
                .filter(word ->
                        word.meaning() == Meaning.KIND
                                || word.domain() == null
                                || word.domain().equals(domain))
                .map(word ->
                        word.meaning() == Meaning.KIND
                                ? word
                                : new Word(word.word(), word.meaning(), null, word.value(), null));
    }

    /** 이름을 읽었더니 고른 종류가 아닌 다른 종류이면 그 종류의 이름. 뜻이 여럿이라 하나로 좁히지 못하면 비운다. */
    public Optional<String> otherKindIn(String name, Long kindId) {
        if (name == null || kindId == null) {
            return Optional.empty();
        }
        Understood read = SentenceParser.parse(name, vocabulary::find);
        // "강아지 방한 패딩"을 사람 옷으로 읽는다. 반려동물용품을 골랐으면 고른 것이 맞다.
        if (PETS.stream().anyMatch(read.tags()::contains) && "반려동물".equals(domainOf(kindId))) {
            return Optional.empty();
        }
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
