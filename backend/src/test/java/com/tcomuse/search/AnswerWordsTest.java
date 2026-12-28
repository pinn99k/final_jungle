package com.tcomuse.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcomuse.support.IntegrationTest;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** 손님의 말과 답을 이은 파일이 질문표, 사전과 맞는지 본다. 질문표의 답이나 사전을 고치면 여기서 드러난다. */
@IntegrationTest
class AnswerWordsTest {

    @Autowired private AnswerWords answers;
    @Autowired private SearchVocabulary vocabulary;
    @Autowired private ObjectMapper json;

    @Test
    @DisplayName("T-277-1 이은 답은 모두 등록 화면에서 고를 수 있는 답이다")
    void usesAnswersOfForms() throws IOException {
        JsonNode questions;
        try (InputStream file = new ClassPathResource("product/questions.yml").getInputStream()) {
            questions = json.valueToTree(new Yaml().<Object>load(file)).path("questions");
        }
        for (AnswerWords.Entry entry : answers.entries()) {
            entry.answers()
                    .forEach((question, fits) -> {
                        List<String> options =
                                questions
                                        .path(question)
                                        .path("options")
                                        .valueStream()
                                        .map(JsonNode::asText)
                                        .toList();
                        assertThat(options).as(entry.word()).containsAll(fits);
                    });
        }
    }

    @Test
    @DisplayName("T-277-1 손님이 쓰는 말은 사전이나 이 파일 가운데 한 곳에만 있다")
    void doesNotRepeatVocabulary() {
        for (AnswerWords.Entry entry : answers.entries()) {
            Set<String> known = new HashSet<>();
            vocabulary
                    .find(
                            Set.copyOf(
                                    entry.allSaid().isEmpty()
                                            ? List.of(entry.word())
                                            : entry.allSaid()))
                    .forEach(word -> known.add(word.word()));
            assertThat(known)
                    .as(entry.word())
                    .isEqualTo(entry.say().isEmpty() ? Set.of(entry.word()) : Set.of());
        }
    }

    @Test
    @DisplayName("T-277-1 종류의 일부를 대신하는 태그는 사전의 이름이다")
    void usesTagsOfVocabulary() {
        for (AnswerWords.Entry entry : answers.entries()) {
            if (entry.tag() != null) {
                assertThat(vocabulary.find(Set.of(entry.word())))
                        .as(entry.word())
                        .allMatch(word ->
                                word.meaning() == Word.Meaning.KIND
                                        && entry.word().equals(word.value()));
                assertThat(vocabulary.canonicalTags(List.of(entry.tag())))
                        .containsExactly(entry.tag());
                assertThat(vocabulary.tagNames()).contains(entry.tag());
            }
        }
    }

    @Test
    @DisplayName("T-277-5 반대인 말도 사전이나 이 파일에 있다")
    void knowsOpposites() {
        Set<String> said = new HashSet<>();
        answers.entries().forEach(entry -> said.addAll(entry.say()));
        for (AnswerWords.Entry entry : answers.entries()) {
            if (entry.opposite() != null) {
                assertThat(
                                said.contains(entry.opposite())
                                        || !vocabulary.find(Set.of(entry.opposite())).isEmpty())
                        .as(entry.opposite())
                        .isTrue();
                assertThat(answers.oppositeOf(entry.opposite())).hasValue(entry.word());
            }
        }
    }
}
