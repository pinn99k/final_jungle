package com.tcomuse.chat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/**
 * 채팅에 {@code chat/profanity.yml}의 말이 있는지 본다.
 *
 * <p>글자가 들어 있는지만 보면 "혹시발송되나요"도 걸린다. 그래서 띄어쓰기로 나눈 말의 앞에서부터 견준다. 대신 "진짜시발"처럼 앞말에 붙여 쓴 욕은 놓칠 수 있다.
 */
@Component
class ProfanityFilter {

    private static final String LIST = "chat/profanity.yml";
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
        Map<String, List<String>> lists = read();
        starts = lists.get("starts");
        anywhere = lists.get("anywhere");
        allowed = lists.get("allowed");
    }

    boolean matches(String text) {
        StringBuilder spelledOut = new StringBuilder();
        for (String word : words(text)) {
            // "시 발"처럼 한 글자씩 띄어 쓴 것은 이어서 본다.
            if (word.length() == 1) {
                spelledOut.append(word);
                continue;
            }
            if (isProfane(word) || isProfaneSpelledOut(spelledOut)) {
                return true;
            }
            spelledOut.setLength(0);
        }
        return isProfaneSpelledOut(spelledOut);
    }

    private boolean isProfane(String word) {
        return allowed.stream().noneMatch(word::startsWith)
                && (starts.stream().anyMatch(word::startsWith)
                        || anywhere.stream().anyMatch(word::contains));
    }

    /** 이어 붙인 글자에는 어디서 말이 시작하는지 남아 있지 않아 모든 자리에서 본다. */
    private boolean isProfaneSpelledOut(StringBuilder letters) {
        for (int i = 0; i < letters.length(); i++) {
            if (isProfane(letters.substring(i))) {
                return true;
            }
        }
        return false;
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

    private static Map<String, List<String>> read() {
        try (InputStream file = new ClassPathResource(LIST).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + LIST, e);
        }
    }
}
