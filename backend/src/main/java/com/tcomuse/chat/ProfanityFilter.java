package com.tcomuse.chat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/**
 * 글에 목록의 말이 있는지 본다. 채팅은 {@code chat/profanity.yml}로, 쇼호스트의 말은 따로 둔 짧은 목록으로 본다.
 *
 * <p>글자가 들어 있는지만 보면 "혹시발송되나요"도 걸린다. 그래서 띄어쓰기로 나눈 말의 앞에서부터 견준다. 대신 "진짜시발"처럼 앞말에 붙여 쓴 욕은 놓칠 수 있다.
 */
@Component
public class ProfanityFilter {

    // 폭이 없는 글자. 화면에는 보이지 않아서 욕 사이에 끼워 넣을 수 있다.
    private static final Pattern INVISIBLE = Pattern.compile("\\p{Cf}+");
    // "시발ㅋㅋ", "ㅋㅋ시발"의 웃음을 떼어 낸다.
    private static final Pattern LAUGHTER = Pattern.compile("[ㅋㅎㅠㅜㅡ]{2,}");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}]+");

    private final List<String> starts;
    private final List<String> anywhere;
    private final List<String> allowed;

    ProfanityFilter() {
        this("chat/profanity.yml");
    }

    public ProfanityFilter(String list) {
        Map<String, List<String>> lists = read(list);
        starts = lists.get("starts");
        anywhere = lists.get("anywhere");
        allowed = lists.get("allowed");
    }

    boolean matches(String text) {
        return find(text).isPresent();
    }

    /** 처음 걸린 말. 글에 적힌 모양이 아니라 목록에 적힌 모양이다. */
    public Optional<String> find(String text) {
        StringBuilder spelledOut = new StringBuilder();
        for (String word : words(text)) {
            // "시 발"처럼 한 글자씩 띄어 쓴 것은 이어서 본다.
            if (word.length() == 1) {
                spelledOut.append(word);
                continue;
            }
            Optional<String> found = findIn(word).or(() -> findSpelledOut(spelledOut));
            if (found.isPresent()) {
                return found;
            }
            spelledOut.setLength(0);
        }
        return findSpelledOut(spelledOut);
    }

    private Optional<String> findIn(String word) {
        if (allowed.stream().anyMatch(word::startsWith)) {
            return Optional.empty();
        }
        return starts.stream()
                .filter(word::startsWith)
                .findFirst()
                .or(() -> anywhere.stream().filter(word::contains).findFirst());
    }

    /** 이어 붙인 글자에는 어디서 말이 시작하는지 남아 있지 않아 모든 자리에서 본다. */
    private Optional<String> findSpelledOut(StringBuilder letters) {
        for (int i = 0; i < letters.length(); i++) {
            Optional<String> found = findIn(letters.substring(i));
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private static List<String> words(String text) {
        String cleaned =
                INVISIBLE
                        .matcher(Normalizer.normalize(text, Normalizer.Form.NFC))
                        .replaceAll("")
                        .toLowerCase(Locale.ROOT);
        List<String> words = new ArrayList<>();
        for (String chunk : SPACES.split(LAUGHTER.matcher(cleaned).replaceAll(" ").strip())) {
            addWords(chunk, words);
        }
        return words;
    }

    /** "시1발놈아"는 한 말로 잇고, "안녕!시발"은 두 말로 나눈다. */
    private static void addWords(String chunk, List<String> words) {
        // "3시.발송"의 '시'는 숫자에 딸린 글자라 뒤와 잇지 않는다.
        if (!chunk.isEmpty() && Character.isDigit(chunk.charAt(0))) {
            words.add(chunk);
            return;
        }
        String single = "";
        for (String piece : NOT_LETTERS.split(chunk)) {
            if (piece.length() == 1) {
                single += piece;
            } else if (!piece.isEmpty()) {
                words.add(single + piece);
                single = "";
            }
        }
        if (!single.isEmpty()) {
            words.add(single);
        }
    }

    private static Map<String, List<String>> read(String list) {
        try (InputStream file = new ClassPathResource(list).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + list, e);
        }
    }
}
