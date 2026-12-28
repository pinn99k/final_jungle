package com.tcomuse.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.search.Understood.TagWords;
import com.tcomuse.search.Word.Meaning;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/** 손님의 말과, 그 말에 맞는 상품 정보의 답({@code search/answers-by-word.yml}). */
@Component
class AnswerWords {

    static final String LIST = "search/answers-by-word.yml";

    /**
     * @param say 손님이 쓰는 말. 사전에 이미 있는 말이면 비어 있다
     * @param sayWithKind 손님이 종류와 함께 말했을 때만 이 뜻인 말. "인덕션 냄비"의 "인덕션"이고, "인덕션"만 적은 손님은 인덕션을 찾는다
     * @param answers 질문의 이름마다, 맞는 답
     * @param tag 종류의 일부를 가리키는 말일 때, 그 종류의 상품이 이 태그에 맞으면 그것이다. 없으면 {@code null}이다
     * @param opposite 이 말과 반대인 말. 없으면 {@code null}이다
     */
    record Entry(
            String word,
            List<String> say,
            List<String> sayWithKind,
            Map<String, List<String>> answers,
            String tag,
            String opposite) {

        Entry {
            say = say == null ? List.of() : say;
            sayWithKind = sayWithKind == null ? List.of() : sayWithKind;
            answers = answers == null ? Map.of() : answers;
        }

        List<String> allSaid() {
            return Stream.concat(say.stream(), sayWithKind.stream()).toList();
        }

        /** {@code products.details}가 이 가운데 하나를 품으면 맞다. */
        private List<String> asJson(ObjectMapper json) {
            List<String> all = new ArrayList<>();
            answers.forEach((question, fits) ->
                    fits.forEach(answer ->
                            all.add(json.valueToTree(Map.of(question, answer)).toString())));
            return all;
        }
    }

    private final List<Entry> entries;
    private final Map<String, List<String>> answers = new LinkedHashMap<>();
    private final Map<String, String> tags = new HashMap<>();
    private final Map<String, String> opposites = new HashMap<>();

    AnswerWords(ObjectMapper json) {
        entries = List.of(json.convertValue(read(), Entry[].class));
        for (Entry entry : entries) {
            answers.put(entry.word(), entry.asJson(json));
            if (entry.tag() != null) {
                tags.put(entry.word(), entry.tag());
            }
            if (entry.opposite() != null) {
                opposites.put(entry.word(), entry.opposite());
                opposites.put(entry.opposite(), entry.word());
            }
        }
    }

    private static Object read() {
        try (InputStream file = new ClassPathResource(LIST).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    List<Entry> entries() {
        return entries;
    }

    /** 사전에는 없지만 답에는 있는 말. 태그처럼 찾는다. */
    List<Word> find(Set<String> words) {
        return find(words, Entry::say);
    }

    /** {@link #find}와 같은데, 문장에 종류가 있을 때만 이렇게 읽는 말. */
    List<Word> findWithKind(Set<String> words) {
        return find(words, Entry::sayWithKind);
    }

    private List<Word> find(Set<String> words, Function<Entry, List<String>> say) {
        return entries.stream()
                .flatMap(entry ->
                        say.apply(entry).stream()
                                .filter(words::contains)
                                .map(said -> new Word(said, Meaning.TAG, null, entry.word(), null)))
                .toList();
    }

    /** 이 말들 가운데 하나에 맞는 답. */
    List<String> answersOf(Collection<String> words) {
        return words.stream()
                .flatMap(word -> answers.getOrDefault(word, List.of()).stream())
                .toList();
    }

    /** 종류의 일부를 가리키는 이 말들을 대신하는 태그. */
    List<String> tagsOf(Collection<String> words) {
        return words.stream().map(tags::get).filter(Objects::nonNull).distinct().toList();
    }

    Optional<String> oppositeOf(String word) {
        return Optional.ofNullable(opposites.get(word));
    }

    /** 사전에서 읽은 뜻이 같은 말에, 답에서 찾는 말을 더한다. */
    Map<String, TagWords> with(Map<String, TagWords> words) {
        entries.forEach(entry -> {
            TagWords same = words.get(entry.word());
            if (same != null) {
                same.onTag().addAll(entry.allSaid());
                entry.allSaid().stream()
                        .filter(said -> !same.inName().contains(said))
                        .forEach(same.inName()::add);
                same.answers().addAll(answers.get(entry.word()));
            }
        });
        return words;
    }
}
