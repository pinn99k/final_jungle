package com.tcomuse.ailine;

import static com.tcomuse.ailine.Wording.ASKING;
import static com.tcomuse.ailine.Wording.CLAUSE_END;
import static com.tcomuse.ailine.Wording.NEGATED;
import static com.tcomuse.ailine.Wording.THERE_IS;
import static com.tcomuse.ailine.Wording.YES;

import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.ailine.ProductFacts.Blocked;
import com.tcomuse.product.ProductEvidence;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 한마디를 상품 하나의 정보와 견준다. AI를 부르지 않는다.
 *
 * <p>숫자({@link NumberCheck}), 정해진 값(소재, 원산지, 방수, 색, 크기)과 재고({@link ValueCheck})만 가린다. 그 밖의 사실과 과장은
 * 모르므로 지나간다.
 */
final class FactCheck {

    /**
     * @param reason 막을 것이 없으면 {@code null}이다
     * @param fact 어긋난 정보의 이름
     * @param stated 숫자나 상품 정보를 말했는가. 근거의 이름이 있어야 말할 수 있다
     */
    record Found(Reason reason, String fact, boolean stated) {}

    private static final Pattern YES_FIRST =
            Pattern.compile("^(?:네|예|넵|그럼요|물론이죠|당연하죠|아니요|아뇨)[\\s,.!]+");

    /** 물은 것이 있다고 먼저 답한 말. "있는데"는 다른 이야기로 이어진다. */
    private static final Pattern THERE_FIRST =
            Pattern.compile(
                    "(?:(?:네|예|넵|그럼요|물론이죠)[\\s,.!]*)?(?:(?:둘\\s*다|아직|지금|재고)\\s*)*있(?:어요|습니다|고요?|죠)(?=[\\s,.!~…]|$)");

    private static final Pattern TOPIC =
            Pattern.compile("(?:이|은|는)?(?<![까나가세래아어해데네고되돼죠려])요\\s*\\?+$");
    private static final Pattern QUESTION_END =
            Pattern.compile("(?:이|인|되|돼|가능한|있)?(?:가|나|냐|까|냐고|는지)?\\s*요?\\s*\\?+$");
    private static final Pattern STATING =
            Pattern.compile("(?:요|다|죠|고|며|지만|는데|니까|거든|네)[\\s.!~…]*$");
    private static final Pattern INVITING =
            Pattern.compile(
                    "\\?|궁금|물어|골라|고르|남겨|채팅|댓글|알려|말씀|보여|볼까|볼게|봐\\s*주|보세요|주세요|들어가|넘어가|이야기|얘기|소개|확인|준비되|기대|걱정(?:은|는|을)?\\s*(?:마|잠|내려|접)|마음에|어떤|어떠");

    private final String text;
    private final NumberCheck numbers;
    private final ValueCheck values;

    private FactCheck(FactWords words, String text, ProductFacts facts, List<String> cited) {
        this.text = text.toLowerCase(Locale.ROOT);
        this.numbers = new NumberCheck(words, facts, Set.copyOf(cited), this.text);
        this.values = new ValueCheck(words, facts);
    }

    /**
     * @param product 상품과 상관없는 말이면 {@code null}이다
     * @param facts AI가 근거로 댄 이름
     */
    static Found check(
            FactWords words,
            String text,
            ProductEvidence product,
            Map<String, String> answers,
            List<String> facts) {
        FactCheck check =
                new FactCheck(words, text, new ProductFacts(words, product, answers), facts);
        List<Blocked> blocked = new ArrayList<>();
        boolean stated = check.text.contains("{가격}");
        blocked.addAll(check.numbers.numbers());
        for (String clause : clauses(check.text)) {
            blocked.addAll(check.values.values(clause));
            blocked.addAll(check.values.choices(clause));
            blocked.addAll(check.values.cares(clause));
            blocked.addAll(check.values.options(clause));
            blocked.addAll(check.values.stock(clause));
            stated |=
                    words.nouns().matcher(clause).find()
                            && STATING.matcher(clause).find()
                            && !INVITING.matcher(clause).find();
        }
        blocked.addAll(check.stockAskedApart());
        boolean said = stated || check.numbers.stated() || check.values.stated();
        // 다른 사실을 먼저 알린다. 고쳐 쓸 때 어느 칸을 볼지 알 수 있다.
        return blocked.stream()
                .filter(Objects::nonNull)
                .min((a, b) -> a.reason().compareTo(b.reason()))
                .map(first -> new Found(first.reason(), first.fact(), true))
                .orElseGet(() -> new Found(null, null, said));
    }

    /** "네이비 있나요? L 있나요? 네, 있어요"는 네이비 L이 있다는 말이다. 이어진 물음과 답을 한 번만 묶어 재고만 본다. */
    private List<Blocked> stockAskedApart() {
        List<String> split = List.of(CLAUSE_END.split(text));
        List<Blocked> blocked = new ArrayList<>();
        for (int from = 0, next; from < split.size(); from = next + 1) {
            next = from;
            while (next < split.size() && split.get(next).endsWith("?")) {
                next++;
            }
            if (next - from > 1 && next < split.size()) {
                String answer =
                        split.subList(next, Math.min(next + 2, split.size())).stream()
                                .filter(each -> !each.endsWith("?"))
                                .collect(Collectors.joining(" "));
                String asked = String.join(" ", split.subList(from, next));
                // "네, 있어요. 베이지도 있어요"의 뒤는 물은 것에 답한 다음에 덧붙인 말이다.
                Matcher there = THERE_FIRST.matcher(answer);
                boolean added =
                        there.lookingAt()
                                && !values.takesBack(
                                        asked,
                                        split.subList(next, split.size()).stream()
                                                .takeWhile(each -> !each.endsWith("?"))
                                                .collect(Collectors.joining(" "))
                                                .substring(there.end()));
                blocked.addAll(values.stock(asked, added ? there.group() : answer));
            }
        }
        return blocked;
    }

    /** 절마다 나눈 글. 묻는 절에는 처음 나오는 답부터 두 절을 붙이되, 나눈 그대로의 글에서만 읽는다. 붙인 글을 다시 붙이지 않는다. */
    static List<String> clauses(String text) {
        List<String> split = List.of(CLAUSE_END.split(text));
        List<String> clauses = new ArrayList<>(split);
        for (int i = 0; i < split.size() - 1; i++) {
            String asked = split.get(i);
            // "방수인가요? 국산인가요? 네, 맞아요"는 둘 다 맞다는 말이다.
            int next = i + 1;
            while (next < split.size() - 1 && split.get(next).endsWith("?")) {
                next++;
            }
            // "국산인가요? 네, 맞아요. 더 궁금한 거 있으세요?"의 뒤 물음까지 붙이면 앞의 답도 묻는 말로 읽힌다.
            // "아니요"나 "글쎄요"는 뒤 물음까지 붙여야 물은 것을 맞다는 말로 읽지 않는다.
            boolean asksAgain =
                    (YES.matcher(split.get(next)).lookingAt()
                                    || THERE_IS.matcher(split.get(next)).lookingAt())
                            && next + 1 < split.size()
                            && split.get(next + 1).endsWith("?");
            String answer =
                    String.join(
                            " ",
                            split.subList(
                                    next, Math.min(next + (asksAgain ? 1 : 2), split.size())));
            if (TOPIC.matcher(asked).find()) {
                // "두께요? 아주 두꺼워요", "XL이요? 재고 있어요"
                String said = YES_FIRST.matcher(answer).replaceFirst("");
                clauses.set(
                        i,
                        TOPIC.matcher(asked).replaceFirst(said.startsWith("맞") ? "이에요, " : " ")
                                + said);
            } else if (asked.endsWith("?")
                    && YES.matcher(answer).lookingAt()
                    && !NEGATED.matcher(answer).find()
                    && !ASKING.matcher(answer).find()) {
                // "거위털인가요? 네, 맞아요"는 거위털이라는 말이다.
                clauses.set(i, QUESTION_END.matcher(asked).replaceFirst("이에요, ") + answer);
            }
        }
        return clauses;
    }
}
