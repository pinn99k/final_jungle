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
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
    private static final Set<String> SIGHS = Set.of("아", "야");
    private static final Pattern ATTACHED = Pattern.compile("^[아야이]");

    private final Pattern starts;
    private final Pattern anywhere;
    private final List<String> allowed;
    private final Pattern joined;

    ProfanityFilter() {
        this("chat/profanity.yml");
    }

    public ProfanityFilter(String list) {
        Map<String, List<String>> lists = read(list);
        // joined와 endings는 쇼호스트의 말을 보는 목록에만 있다. 없으면 나누지 않고, 뒤에 무엇이 붙어도 걸린다.
        String endings = String.join("|", lists.getOrDefault("endings", List.of("(?s:.*)")));
        starts = Pattern.compile("^" + anyOf(lists.get("starts")) + "(?:" + endings + ")$");
        anywhere = Pattern.compile(anyOf(lists.get("anywhere")) + "(?:" + endings + ")$");
        allowed = lists.get("allowed");
        joined =
                Pattern.compile(
                        "(?="
                                + String.join("|", lists.getOrDefault("joined", List.of("(?!)")))
                                + ")");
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

    /**
     * 받아쓴 말에서 처음 걸린 말. 글에 적힌 모양이 아니라 목록에 적힌 모양이다.
     *
     * <p>받아쓰기는 맞춤법대로 띄어 적어서 채팅처럼 한 글자 말을 모두 이으면 "두 병 신 제품"도 걸린다. 그래서 "아"나 "야" 바로 뒤에서만 잇는다. 대신 앞말에
     * 붙여 적은 "아", "야", "이"는 떼고도 본다. "꽃병 신상품"을 붙여 적기도 해서, 걸린 말 뒤에 목록의 {@code endings}에 없는 말이 붙어 있으면
     * 넘어간다.
     */
    public Optional<String> findSpoken(String text) {
        List<String> words = words(joined.matcher(text).replaceAll(" "));
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            Optional<String> found =
                    word.length() == 1
                            ? findSpelledOut(words, i)
                            : findIn(word)
                                    .or(() -> findIn(ATTACHED.matcher(word).replaceFirst("")));
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** "아 두 병 신 제품"이 걸리지 않게, 이은 글자가 목록의 말로 시작할 때만 찾은 것으로 본다. */
    private Optional<String> findSpelledOut(List<String> words, int from) {
        if (from == 0 || !SIGHS.contains(words.get(from - 1))) {
            return Optional.empty();
        }
        String letters =
                words.stream()
                        .skip(from)
                        .takeWhile(word -> word.length() == 1)
                        .collect(Collectors.joining());
        return findIn(letters).filter(letters::startsWith);
    }

    private boolean isProfane(String word) {
        return findIn(word).isPresent();
    }

    private Optional<String> findIn(String word) {
        if (allowed.stream().anyMatch(word::startsWith)) {
            return Optional.empty();
        }
        return Stream.of(starts, anywhere)
                .map(list -> list.matcher(word))
                .filter(Matcher::find)
                .map(found -> found.group(1))
                .findFirst();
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

    private static String anyOf(List<String> words) {
        return words.stream().map(Pattern::quote).collect(Collectors.joining("|", "(", ")"));
    }

    private static Map<String, List<String>> read(String list) {
        try (InputStream file = new ClassPathResource(list).getInputStream()) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + list, e);
        }
    }
}
