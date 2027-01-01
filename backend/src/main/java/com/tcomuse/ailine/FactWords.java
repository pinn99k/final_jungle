package com.tcomuse.ailine;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** 상품 정보를 말하는지 볼 때 찾는 말({@code ailine/words.yml}). 뜻은 그 파일의 맨 위에 적혀 있다. */
record FactWords(
        List<Group> groups,
        List<Word> colors,
        List<Word> cares,
        Map<String, List<Choice>> choices,
        Pattern nouns) {

    private static final String LIST = "ailine/words.yml";

    record Group(List<String> fields, Pattern claims, List<Word> words) {}

    /**
     * @param say 문장에서 찾는 말
     * @param is 상품 정보에서 찾는 말
     */
    record Word(Pattern say, Pattern is) {}

    /**
     * @param means 이 말이 맞는 답
     * @param denied "식기세척기에 넣으면 안 돼요"처럼 아니라고 했을 때 맞는 답. 비어 있으면 아니라는 말은 견주지 않는다
     * @param negative "안 매워요"처럼 말 자체에 아니라는 뜻이 들어 있다
     */
    record Choice(Pattern say, List<String> means, List<String> denied, boolean negative) {}

    @SuppressWarnings("unchecked")
    static FactWords read() {
        Map<String, Object> file;
        try (InputStream list = new ClassPathResource(LIST).getInputStream()) {
            file = new Yaml().load(list);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + LIST, e);
        }
        return new FactWords(
                ((List<Map<String, Object>>) file.get("groups"))
                        .stream()
                                .map(group ->
                                        new Group(
                                                (List<String>) group.get("fields"),
                                                Pattern.compile((String) group.get("claims")),
                                                words((Map<String, Object>) group.get("words"))))
                                .toList(),
                words((Map<String, Object>) file.get("colors")),
                words((Map<String, Object>) file.get("cares")),
                ((Map<String, List<Map<String, Object>>>) file.get("choices"))
                        .entrySet().stream()
                                .collect(
                                        Collectors.toMap(
                                                Map.Entry::getKey,
                                                each ->
                                                        each.getValue().stream()
                                                                .map(FactWords::choice)
                                                                .toList())),
                Pattern.compile((String) file.get("nouns")));
    }

    private static Choice choice(Map<String, Object> written) {
        return new Choice(
                Pattern.compile((String) written.get("say")),
                answers(written.get("means")),
                answers(written.get("denied")),
                Boolean.TRUE.equals(written.get("negative")));
    }

    private static List<String> answers(Object written) {
        return written == null
                ? List.of()
                : ((List<?>) written).stream().map(String::valueOf).toList();
    }

    private static List<Word> words(Map<String, Object> written) {
        return written.values().stream()
                .map(each ->
                        each instanceof Map<?, ?> both
                                ? new Word(
                                        Pattern.compile((String) both.get("say")),
                                        Pattern.compile((String) both.get("is")))
                                : new Word(
                                        Pattern.compile((String) each),
                                        Pattern.compile((String) each)))
                .toList();
    }
}
