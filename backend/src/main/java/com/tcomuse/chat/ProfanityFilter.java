package com.tcomuse.chat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/**
 * 채팅에 {@code chat/profanity.yml}의 말이 있는지 본다.
 *
 * <p>글자가 들어 있는지만 보면 "혹시발송되나요"도 걸린다. 그래서 띄어쓰기로 나눈 말의 앞에서부터 견준다. 대신 "진짜시발"처럼 앞말에 붙여 쓴 욕은 놓칠 수 있다.
 *
 * <p>글자의 모양을 바꿔 쓴 것은 {@code respelled}에 적은 말만 찾는다.
 */
@Component
class ProfanityFilter {

    private static final String LIST = "chat/profanity.yml";
    // 폭이 없는 글자. 화면에는 보이지 않아서 욕 사이에 끼워 넣을 수 있다.
    private static final Pattern INVISIBLE = Pattern.compile("\\p{Cf}+");
    // "시발ㅋㅋ", "ㅋㅋ시발"의 웃음을 떼어 낸다.
    private static final Pattern LAUGHTER = Pattern.compile("[ㅋㅎㅠㅜㅡ]{2,}");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    // 다음 줄과 잇지 않는 줄. 숫자나, PersonalInfo가 번호를 가린 *가 있거나, 욕을 나눠 썼다기에는 길거나, "감사"를 줄인 "ㄱㅅ"이다.
    private static final Pattern NOT_JOINED = Pattern.compile("[\\d*]|.{21}|^ㄱㅅ\\P{L}*$");
    private static final Pattern NUMBER_FIRST = Pattern.compile("\\P{L}*\\d");
    private static final Pattern ONLY_LEADS = Pattern.compile("[ㄱ-ㅎ]+");
    private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}]+");
    private static final Pattern SYMBOLS = Pattern.compile("[^\\p{L}\\p{N}]+");

    // 한글의 첫소리, 가운뎃소리, 끝소리를 유니코드 순서대로 적었다. 줄마다 낱자, 영문 자판의 글쇠, 소리 나는 대로 쓰는 영문이다.
    private static final String[][] LEADS = {
        "ㄱ ㄲ ㄴ ㄷ ㄸ ㄹ ㅁ ㅂ ㅃ ㅅ ㅆ ㅇ ㅈ ㅉ ㅊ ㅋ ㅌ ㅍ ㅎ".split(" "),
        "r r s e e f a q q t t d w w c z x v g".split(" "),
        "g|k,kk|gg,n,d,tt|dd,r|l,m,b|v,pp|bb,sh?,ss,,j,jj,ch,k,t,p,h".split(",")
    };
    private static final String[][] VOWELS = {
        "ㅏ ㅐ ㅑ ㅒ ㅓ ㅔ ㅕ ㅖ ㅗ ㅘ ㅙ ㅚ ㅛ ㅜ ㅝ ㅞ ㅟ ㅠ ㅡ ㅢ ㅣ".split(" "),
        "k o i o j p u p h hk ho hl y n nj np nl b m ml l".split(" "),
        "a ae ya yae eo|u e yeo|yu ye o wa wae oe yo u|oo wo we wi yu eu ui i|ee".split(" ")
    };
    // 맨 앞은 받침이 없는 글자다.
    private static final String[][] TAILS = {
        " ㄱ ㄲ ㄳ ㄴ ㄵ ㄶ ㄷ ㄹ ㄺ ㄻ ㄼ ㄽ ㄾ ㄿ ㅀ ㅁ ㅂ ㅄ ㅅ ㅆ ㅇ ㅈ ㅊ ㅋ ㅌ ㅍ ㅎ".split(" "),
        " r r rt s sw sg e f fr fa fq ft fx fv fg a q qt t t d w c z x v g".split(" "),
        " k|g k k n n n t l k m l l l l l m p|b p t|s t|s ng t|j t k t p t".split(" ")
    };
    // TAILS에서 겹받침의 자리
    private static final int[] DOUBLE_TAILS = {3, 5, 6, 9, 10, 11, 12, 13, 14, 15, 18};

    private final List<String> starts;
    private final List<String> anywhere;
    private final List<String> allowed;
    private final Pattern whole;
    private final Pattern alone;
    private final List<Pattern> respelled;
    // "ㅅㅂ"처럼 첫소리만 적은 말
    private final List<String> onlyLeads;

    ProfanityFilter() {
        Map<String, List<String>> lists = read();
        starts = lists.get("starts");
        anywhere = lists.get("anywhere");
        allowed = lists.get("allowed");
        // 앞뒤에 붙은 웃음과 기호는 떼고 본다. "ㅎㅎㅗ"는 ㅎ을 치다 빗나간 것일 수 있어 앞의 ㅎ은 떼지 않는다.
        // "ㅗㅜ"(오우)와 "^ㅗ^"(웃는 얼굴)가 걸리지 않게, 뒤에서는 ㅜ 하나와 ^를 떼지 않는다.
        whole =
                Pattern.compile(
                        " [ㅋㅡ^_.~!-]*(?:%s)(?:[ㅋㅎ]|[ㅠㅜㅡ]{2,}+|[^\\p{L} ^])* "
                                .formatted(String.join("|", lists.get("whole"))));
        alone =
                Pattern.compile(
                        "[ㅋㅎㅠㅜㅡ]*(?:(?:%s)[ㅋㅎㅠㅜㅡ]*)+"
                                .formatted(String.join("|", lists.get("alone"))));
        respelled =
                lists.getOrDefault("respelled", List.of()).stream()
                        .map(word -> respell(word, lists.get("starts").contains(word)))
                        .toList();
        onlyLeads =
                lists.get("starts").stream()
                        .filter(word -> ONLY_LEADS.matcher(word).matches())
                        .toList();
    }

    boolean matches(String text) {
        return hasProfaneWord(text)
                || hasWhole(text)
                || isAlone(text)
                || chunks(text).stream()
                        .filter(chunk -> !Character.isDigit(chunk.charAt(0)))
                        .anyMatch(chunk -> isSplit(List.of(NOT_LETTERS.split(chunk))));
    }

    /**
     * 같은 사람이 바로 앞에 쓴 글과 이으면 욕이 되는지 본다. {@code before}는 오래된 것이 앞에 온다.
     *
     * <p>"한 병" 다음 줄의 "신청할게요"나 "오후3시" 다음 줄의 "발송돼요?"가 걸리지 않게, 띄어쓰기와 숫자 없이 한 마디만 쓴 줄만 이번 글의 첫 마디와 잇는다.
     */
    boolean matches(List<String> before, String text) {
        List<String> said = chunks(text);
        if (said.isEmpty() || NUMBER_FIRST.matcher(said.getFirst()).lookingAt()) {
            return false;
        }
        List<String> pieces = new ArrayList<>(List.of(said.getFirst()));
        for (String line : before.reversed()) {
            List<String> words = chunks(line);
            if (words.size() > 1 || NOT_JOINED.matcher(String.join("", words)).find()) {
                break;
            }
            pieces.addAll(0, words);
        }
        return isSplit(List.of(NOT_LETTERS.split(String.join("/", pieces))));
    }

    private boolean hasProfaneWord(String text) {
        StringBuilder spelledOut = new StringBuilder();
        for (String word : words(text)) {
            // "시 발"처럼 한 글자씩 띄어 쓴 것은 이어서 본다.
            if (word.length() == 1) {
                spelledOut.append(word);
                continue;
            }
            if (isProfane(word) || isRespelled(word) || isProfaneSpelledOut(spelledOut)) {
                return true;
            }
            spelledOut.setLength(0);
        }
        return isProfaneSpelledOut(spelledOut);
    }

    /** "개새"처럼 멀쩡한 말("개새우")의 앞부분이기도 한 욕은 말 하나가 통째로 같을 때만 막는다. "미친 놈"처럼 띄어 쓴 말도 본다. */
    private boolean hasWhole(String text) {
        String spaced = " " + String.join(" ", SPACES.split(clean(text).strip())) + " ";
        return whole.matcher(spaced).find();
    }

    /** "꺼져"처럼 욕은 아니어도 쏘아붙이는 말은 글 전체가 그 말뿐일 때만 막는다. "화면이 꺼져요"나 "70 나가"는 올린다. */
    private boolean isAlone(String text) {
        return alone.matcher(SYMBOLS.matcher(clean(text)).replaceAll("")).matches();
    }

    private boolean isProfane(String word) {
        return allowed.stream().noneMatch(word::startsWith)
                && (starts.stream().anyMatch(word::startsWith)
                        || anywhere.stream().anyMatch(word::contains));
    }

    private boolean isRespelled(String word) {
        return allowed.stream().noneMatch(word::startsWith)
                && respelled.stream().anyMatch(spelling -> spelling.matcher(word).find());
    }

    /** 이어 붙인 글자에는 어디서 말이 시작하는지 남아 있지 않아 모든 자리에서 본다. */
    private boolean isProfaneSpelledOut(StringBuilder letters) {
        for (int i = 0; i < letters.length(); i++) {
            String rest = letters.substring(i);
            if (isProfane(rest) || startsRespelled(rest)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 기호나 줄로 나눈 조각을 이으면 욕이 되는지 본다. "화병/신발"이 걸리지 않게 조각의 처음에서 시작하는 말만 찾는다.
     *
     * <p>{@code respelled}의 말과 "ㅅㅂ"처럼 첫소리만 적은 말만 찾는다. 목록을 모두 보면 "야" 다음의 "설마"나 "미친" 다음의 "넘 예뻐요"도
     * 걸린다.
     */
    private boolean isSplit(List<String> pieces) {
        for (int i = 0; i < pieces.size() - 1; i++) {
            String letters = String.join("", pieces.subList(i, pieces.size()));
            if (startsRespelled(letters) || onlyLeads.stream().anyMatch(letters::startsWith)) {
                return true;
            }
        }
        return false;
    }

    private boolean startsRespelled(String letters) {
        return allowed.stream().noneMatch(letters::startsWith)
                && respelled.stream().anyMatch(spelling -> spelling.matcher(letters).lookingAt());
    }

    /** 글자마다 다른 모양으로 쓴 말을 찾는 식. "qudtls", "byeongsin", "ㅂㅕㅇ신", "병ㅅ", "볎싮"과 이것을 섞은 것이다. */
    private static Pattern respell(String word, boolean onlyAtStart) {
        String from = onlyAtStart ? "^" : "";
        // 모두 첫소리만 적은 것은 다른 말의 줄임일 수 있어서 "ㅅㅂ"처럼 목록에 따로 적은 것만 막는다.
        String notOnlyLeads = "(?![ㄱ-ㅎ]{" + word.length() + "})";
        return Pattern.compile(
                word.chars()
                        .mapToObj(syllable -> respell((char) syllable))
                        .collect(Collectors.joining("", from + notOnlyLeads, "")));
    }

    private static String respell(char syllable) {
        String parts = Normalizer.normalize(String.valueOf(syllable), Normalizer.Form.NFD);
        int lead = parts.charAt(0) - '\u1100';
        int vowel = parts.charAt(1) - '\u1161';
        int tail = parts.length() == 3 ? parts.charAt(2) - '\u11A7' : 0;
        String typed = typed(LEADS, lead) + typed(VOWELS, vowel) + typed(TAILS, tail);
        String sounded =
                "(?:%s)(?:%s)(?:%s)".formatted(LEADS[2][lead], VOWELS[2][vowel], TAILS[2][tail]);
        // "밝", "값"처럼 실제로 쓰는 글자는 KS X 1001에 있다. 거기에 없는 겹받침만 일부러 붙인 것으로 본다.
        CharsetEncoder everyday = Charset.forName("EUC-KR").newEncoder();
        StringBuilder overloaded = new StringBuilder("[");
        for (int doubleTail : DOUBLE_TAILS) {
            char letter = (char) (syllable - tail + doubleTail);
            if (!everyday.canEncode(letter)) {
                overloaded.append(letter);
            }
        }
        overloaded.append("]");
        return "(?:%s|%s|%s|%s|%s)".formatted(syllable, typed, sounded, LEADS[0][lead], overloaded);
    }

    private static String typed(String[][] table, int i) {
        return "(?:%s|%s)".formatted(table[0][i], table[1][i]);
    }

    private static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        for (String chunk : chunks(text)) {
            addWords(chunk, words);
        }
        return words;
    }

    private static String clean(String text) {
        return INVISIBLE
                .matcher(Normalizer.normalize(text, Normalizer.Form.NFC))
                .replaceAll("")
                .toLowerCase(Locale.ROOT);
    }

    /** 띄어쓰기로 나눈다. */
    private static List<String> chunks(String text) {
        String spaced = LAUGHTER.matcher(clean(text)).replaceAll(" ").strip();
        return spaced.isEmpty() ? List.of() : List.of(SPACES.split(spaced));
    }

    /** "시1발놈아"는 한 말로 잇고, "안녕!시발"은 두 말로 나눈다. */
    private static void addWords(String chunk, List<String> words) {
        // "3시.발송"의 '시'는 숫자에 딸린 글자라 뒤와 잇지 않는다.
        if (Character.isDigit(chunk.charAt(0))) {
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
