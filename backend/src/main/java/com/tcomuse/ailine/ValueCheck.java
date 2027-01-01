package com.tcomuse.ailine;

import static com.tcomuse.ailine.ProductFacts.sizeOf;
import static com.tcomuse.ailine.Wording.ASKING;
import static com.tcomuse.ailine.Wording.CLAUSE_END;
import static com.tcomuse.ailine.Wording.COLOR_TALK;
import static com.tcomuse.ailine.Wording.JOSA;
import static com.tcomuse.ailine.Wording.LINKED;
import static com.tcomuse.ailine.Wording.NEGATED;
import static com.tcomuse.ailine.Wording.NOT_SAID;
import static com.tcomuse.ailine.Wording.SIZE_TALK;
import static com.tcomuse.ailine.Wording.THERE_IS;
import static com.tcomuse.ailine.Wording.YES;
import static com.tcomuse.ailine.Wording.aboutIt;
import static com.tcomuse.ailine.Wording.betweenCommas;
import static com.tcomuse.ailine.Wording.near;

import com.tcomuse.ailine.FactWords.Choice;
import com.tcomuse.ailine.FactWords.Group;
import com.tcomuse.ailine.FactWords.Word;
import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.ailine.ProductFacts.Blocked;
import com.tcomuse.ailine.ProductFacts.Field;
import com.tcomuse.ailine.ProductFacts.Said;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 정해진 값(소재, 원산지, 방수처럼 고르는 값), 파는 색과 크기, 품절인지를 한 문장씩 견준다. */
final class ValueCheck {

    private static final String NONE = "안\\s*(?:들|넣|썼|쓴|섞)|없는|없어요|없습|(?:들어\\s*있|들어가|쓰|넣|섞)지\\s*않";
    private static final Pattern WITHOUT = Pattern.compile("^[^,.]{0,12}?(?:" + NONE + ")");

    /** 정해진 값 바로 뒤에서 그 값이 아니라고 하는 말 */
    private static final Pattern DENIED =
            Pattern.compile(
                    "\\s*(?:털|산)?\\s*(?:이|가|은|는|도|을|를)?\\s*(?:(?:하나도|전혀|아예|한\\s*[가-힣]{1,3}도)\\s*)?(?:아니에요|아니고|아니라\\s|아닙|아녜요|"
                            + NONE
                            + ")");

    private static final Pattern CARE_END = Pattern.compile("[.!\\n]");
    private static final Pattern ALLOWED =
            Pattern.compile(
                    "(?:셔도|해도|려도|써도|어도|워도)\\s*(?!안\\s*(?:돼|되|된|됩|좋)|(?:되|좋|괜찮)지[는도]?\\s*않|되는\\s*(?:건|게|것[은이])\\s*아니|못)[가-힣]");

    /** "넣어도 벗겨지지 않아요", "망가질 걱정 없어요"처럼 나쁜 일이 없다는 말. 아니라고 했을 때의 답이 있는 값에만 쓴다 */
    private static final Pattern NO_HARM =
            Pattern.compile("^[가-힣]{0,2}(?:지[는도]?\\s*않|질?\\s*(?:걱정|염려|일)[은이도]?\\s*없)");

    private static final Pattern HARMED = Pattern.compile("안\\s*(?:상하|상해|망가|벗겨)$");
    private static final Pattern CARED = Pattern.compile("세탁|돌려|돌리세|가능|쓸\\s*수|써도|권장|추천|괜찮|돼요");
    private static final Pattern USED =
            Pattern.compile("돌리|돌려|돌릴|넣|써도|쓰셔|쓰시|쓸\\s*수|하셔도|해도|하시면|하세요|가능|돼요|됩니다|괜찮|맡기|맡겨");
    private static final Pattern ALL = Pattern.compile("(?:모두|전부|다|오직|100\\s*(?:%|퍼센트|프로))\\s*$");
    private static final Pattern PARTLY =
            Pattern.compile("(?:100\\s*(?:%|퍼센트|프로)|순|통|전부|모두|만)\\s*$");
    // "새우를 쓴 제품과 같은 시설"의 새우는 든 것이 아니다.
    private static final Pattern SAME_PLACE = Pattern.compile("제품과|시설");
    private static final Pattern FAR_DENIED = Pattern.compile("[은는이가]\\s*(?:아니|아닙|아녜|아닌)");
    private static final Pattern SOLD_OUT =
            Pattern.compile(
                    "까지\\s*(?:다\\s*|모두\\s*)?(?:나갔|팔렸)|품절(?:이에|이라|이고|이네|이죠|인데|입니|됐|되었|된\\s|\\s*상태)|(?:다|모두|전부|완전히?)\\s*(?:팔렸|팔려|나갔|나가서|소진)"
                            + "|완판|동\\s*났|동이\\s*났|매진(?:이에|이라|됐|되었|입니)|솔드\\s?아웃|재고(?:가|는|도)?\\s*(?:하나도\\s*|다\\s*)?(?:없|떨어)|안\\s*남았|남지\\s*않았");
    // "얼마 안 남았어요"는 아직 있다는 말이고, "하나도 안 남았어요"는 다 팔렸다는 말이다.
    private static final Pattern LITTLE =
            Pattern.compile(
                    "(?:밖에|얼마|많이|별로|몇\\s*[가-힣]{1,2})\\s*(?:안\\s*남|남지\\s*않)[가-힣]*|거의\\s*(?:다\\s*|모두\\s*)?(?:팔|나갔|안\\s*남|남지\\s*않)[가-힣]*");
    private static final Pattern IN_STOCK =
            Pattern.compile(
                    "(?:살|구매하실|주문하실|구입하실|담으실|만나보실|가져가실|받으실)\\s*수\\s*있(?!나|냐|을까|는지|었)|(?:구매|주문|구입)\\s*(?:이|은)?\\s*(?:가능|돼요|됩니다)"
                            + "|재고(?:가|는|도)?\\s*(?:아직\\s*|많이\\s*|조금\\s*)?(?:있|넉넉|충분|여유|남아|남았)|(?:수량|물량)(?:이|은|도)?\\s*(?:아직\\s*)?(?:있|넉넉|충분|여유|남아|남았)"
                            + "|(?:잔뜩|넉넉히|많이|충분히)\\s*(?:가져|준비|들여|챙겨)|(?:아직|조금)\\s*남|남아\\s*있");

    /** 사 달라는 말. 상품 정보를 말한 것은 아니지만, 다 팔렸으면 틀린 말이다. */
    private static final Pattern BUY_NOW =
            Pattern.compile(
                    "(?:구매|주문|구입)\\s*(?:하세요|해\\s*주세요|해\\s*보세요|하시면\\s*(?:돼|됩)|주세요|서두르)|담아\\s*(?:주세요|두세요|보세요)|담으시면\\s*(?:돼|됩)|바로\\s*(?:출고|발송|보내)|주문\\s*(?:들어가|받)|(?:구매|주문|구입|결제)\\s*하(?:시면|면)");

    private static final Pattern RESTOCK = Pattern.compile("입고|예약|알림|들어오");
    private static final Pattern ONLY_ONE =
            Pattern.compile(
                    "(?:하나|한\\s*가지|한\\s*색|단색|단일|한\\s*종류)\\s*(?:색상|색|컬러|사이즈|크기)?\\s*(?:뿐|만|밖에|로만)");

    /** "그건 없고 다른 색은 있어요" */
    private static final Pattern OTHER_ONE =
            Pattern.compile("다른\\s*(?:색|컬러|사이즈|크기|조합|건|거|것)|없(?:고|지만|는데)");

    private static final Pattern OTHERS = Pattern.compile("다른|나머지|말고|빼고|제외|외에");
    // "베이지는 넉넉한데 네이비는 M만 남았어요"
    private static final Pattern PART_END = Pattern.compile(CLAUSE_END.pattern() + "|,|(?<=데)\\s+");

    /** "네이비 L은 지금 없어요"의 L. "재고 걱정은 없어요"의 걱정도 읽으므로 무엇인지 따로 본다. */
    private static final Pattern NONE_OF =
            Pattern.compile(
                    "([가-힣a-z0-9]+?)[은는이가도]?\\s*(?:(?:지금|현재|이제|아직|당장|아쉽게도)[은는]?\\s*)*없(?!이)");

    /** 아직 있다는 말. "곧 품절이에요", "품절됐다가 다시 들어왔어요", "없어서 못 팔아요" */
    private static final Pattern STILL = Pattern.compile("곧\\s|다가\\s|없어서\\s*못");

    private static final Pattern ASKED_ONE = Pattern.compile("그\\s*(?:조합|색|컬러|건|거)");
    private static final Pattern THAT_ONE = Pattern.compile("조합|색상?|컬러|사이즈|크기|그건|그거");

    /** "네이비는 M만 남았어요"의 M */
    private static final Pattern ONLY =
            Pattern.compile(
                    "([가-힣a-z0-9]+?)\\s*(?:색상?|컬러|사이즈)?\\s?(?:밖에|뿐|만(?=\\s*(?:$|지금|아직|재고|남|있|가능|구매|주문|살|돼|되|준비))(?!.*(?:아니|아닙|않)))");

    private static final Pattern UP_TO_TOPIC = Pattern.compile("^.*[은는]\\s");

    /** "있나요?", "있을까요?"의 묻는 꼴 */
    private static final Pattern ASKED = Pattern.compile("(?:을까|나|까|냐고|죠|세)?요?\\s*\\?+");

    private static final Pattern EVERY =
            Pattern.compile("빠짐없이|(?:^|\\s)(?:다|모두|전부)\\s*(?:다\\s*)?(?:있|구매|주문|준비|바로|살)");
    private static final Pattern THERE =
            Pattern.compile("(?<=있|나와|나오)(?:어서|서|으니까?|는데|고|으면|니까?|면)\\s");
    private static final Pattern NOT_THERE = Pattern.compile("[^,]{0,4}지[는도]?\\s*않");
    private static final Pattern OFFERED =
            Pattern.compile(
                    "있|뿐|밖에|판매|나와|나왔|나오|나옵|나온|준비|까지|부터|골라|고르|선택|색상|컬러|색깔|사이즈|구성|가지|이에요|예요|입니다|구매|주문");
    private static final Pattern WEARING =
            Pattern.compile("매치|코디|어울|받쳐|배경|조명|하늘은|눈처럼|평소|입으시는|입는\\s|입던|신으시는|신는\\s|신던");
    // "두꺼운 니트 위에 입으세요"
    private static final Pattern WITH_OTHER =
            Pattern.compile("\\s*[가-힣]{0,4}\\s*(?:위에|안에|밑에|속에|이랑|랑\\s|와\\s|과\\s)");
    // 뒤의 괄호나 쌍점, 함량을 건너뛰고 바로 앞의 이름. "돼지고기 12%(국산)"의 돼지고기다.
    private static final Pattern NAME_BEFORE =
            Pattern.compile("([가-힣]+)(?:\\s*[0-9.]+\\s*%)?[\\s:：(（]*$");

    private final FactWords words;
    private final ProductFacts facts;
    private final ProductEvidence product;
    private final List<Field> fields;
    private boolean stated;

    ValueCheck(FactWords words, ProductFacts facts) {
        this.words = words;
        this.facts = facts;
        this.product = facts.product();
        this.fields = facts.fields();
    }

    boolean stated() {
        return stated;
    }

    List<Blocked> values(String clause) {
        List<Blocked> blocked = new ArrayList<>();
        for (Group group : words.groups()) {
            for (Word word : group.words()) {
                Matcher said = word.say().matcher(clause);
                while (said.find()) {
                    String after = clause.substring(said.end());
                    if (!group.claims().matcher(after).lookingAt()
                            && !DENIED.matcher(after).lookingAt()) {
                        continue;
                    }
                    stated = true;
                    String before = clause.substring(0, said.start());
                    if (isClaimed(clause, after)) {
                        blocked.add(value(group, word, before));
                    } else if (DENIED.matcher(after).lookingAt()
                            && !ASKING.matcher(clause).find()
                            && !PARTLY.matcher(before).find()) {
                        blocked.add(denied(group, word, before, WITHOUT.matcher(after).find()));
                    }
                }
            }
        }
        return blocked;
    }

    private List<Field> fieldsOf(Group group) {
        return fields.stream()
                .filter(field -> field.key() != null && group.fields().contains(field.key()))
                .toList();
    }

    /** "밀가루가 안 들어간 만두"가 밀가루가 든 만두를 말한 것이면 틀리다. */
    private Blocked denied(Group group, Word word, String before, boolean without) {
        String of = nameBefore(before);
        return fieldsOf(group).stream()
                .filter(field -> {
                    List<Word> named = of.isEmpty() ? List.of() : valuesOf(group, field.text(), of);
                    // "겉감은 면이 아니에요"는 안감이 면이어도 맞다.
                    return named.isEmpty()
                            ? group.words().stream()
                                            .filter(each -> each.is().matcher(field.text()).find())
                                            .toList()
                                            .equals(List.of(word))
                                    || without && word.is().matcher(field.text()).find()
                            : named.equals(List.of(word));
                })
                .findFirst()
                .map(field -> new Blocked(Reason.MISMATCH, field.name()))
                .orElse(null);
    }

    /** 바로 앞의 이름. 없으면 이 문장에서 가장 가까운, 상품 정보에 값이 적힌 이름이다. "고춧가루까지 전부 국산" */
    private String nameFor(Group group, List<Field> written, String before) {
        String next = nameBefore(before);
        if (written.stream().anyMatch(field -> !valuesOf(group, field.text(), next).isEmpty())) {
            return next;
        }
        String nearest = "";
        for (Field field : written) {
            for (Word word : group.words()) {
                for (Matcher is = word.is().matcher(field.text()); is.find(); ) {
                    String name = nameBefore(field.text().substring(0, is.start()));
                    if (name.length() > 1
                            && before.contains(name)
                            && (nearest.isEmpty()
                                    || before.lastIndexOf(name) > before.lastIndexOf(nearest))) {
                        nearest = name;
                    }
                }
            }
        }
        return nearest.isEmpty() ? next : nearest;
    }

    private Blocked value(Group group, Word word, String before) {
        List<Field> written = fieldsOf(group);
        String of = nameFor(group, written, before);
        if (group.fields().contains("originType")
                && ALL.matcher(before).find()
                && (of.isEmpty() || before.contains("부터"))) {
            // "밀가루부터 배추까지 모두 국산"은 하나라도 수입산이면 틀리다.
            Field mixed = mixedOrigin(group, word, written);
            if (mixed != null) {
                return new Blocked(Reason.MISMATCH, mixed.name());
            }
        }
        // "돼지고기는 미국산"을 "돼지고기 12%(국산), 밀(미국산)"과 견준다.
        List<Field> named =
                of.isEmpty()
                        ? List.of()
                        : written.stream()
                                .filter(field -> !valuesOf(group, field.text(), of).isEmpty())
                                .toList();
        if (!named.isEmpty()) {
            return named.stream()
                            .anyMatch(field -> valuesOf(group, field.text(), of).contains(word))
                    ? null
                    : new Blocked(Reason.MISMATCH, named.getFirst().name());
        }
        boolean known =
                fields.stream()
                        .anyMatch(field -> {
                            Matcher is = word.is().matcher(field.text());
                            while (is.find()) {
                                String after = near(field.text().substring(is.end()));
                                if (!NEGATED.matcher(after).find()
                                        && !SAME_PLACE.matcher(after).find()) {
                                    return true;
                                }
                            }
                            return false;
                        });
        if (known || written.isEmpty()) {
            return null;
        }
        // questions.yml이 아니라 이 묶음에 적은 차례로 고른다. 충전재가 없는 상품이면 소재다.
        return group.fields().stream()
                .flatMap(key -> written.stream().filter(field -> field.key().equals(key)))
                .findFirst()
                .map(field -> new Blocked(Reason.MISMATCH, field.name()))
                .orElseThrow();
    }

    private static Field mixedOrigin(Group group, Word word, List<Field> written) {
        return written.stream()
                .filter(field -> "ingredients".equals(field.key()))
                .filter(field ->
                        group.words().stream()
                                .anyMatch(each ->
                                        each != word && each.is().matcher(field.text()).find()))
                .findFirst()
                .orElse(null);
    }

    /** 이 이름에 적힌 값들. */
    private static List<Word> valuesOf(Group group, String text, String of) {
        return group.words().stream()
                .filter(word -> {
                    Matcher is = word.is().matcher(text);
                    while (is.find()) {
                        if (nameBefore(text.substring(0, is.start())).equals(of)) {
                            return true;
                        }
                    }
                    return false;
                })
                .toList();
    }

    private static String nameBefore(String text) {
        Matcher name = NAME_BEFORE.matcher(text);
        return name.find() ? JOSA.matcher(name.group(1)).replaceFirst("") : "";
    }

    List<Blocked> choices(String clause) {
        List<Blocked> blocked = new ArrayList<>();
        words.choices()
                .forEach((key, choices) -> {
                    for (Choice choice : choices) {
                        // "걱정 같은 건 하지 마시고"가 길게 끼면 그 말을 빼고 다시 찾는다.
                        String told =
                                choice.say().matcher(clause).find() ? clause : aboutIt(clause);
                        Matcher said = choice.say().matcher(told);
                        if (!said.find()) {
                            continue;
                        }
                        stated = true;
                        String rest = told.substring(said.end());
                        String after = aboutIt(rest);
                        String within = aboutIt(said.group());
                        // "방수 돼요"의 '돼'까지 찾는 말에 들어 있어, 아니라는 말은 찾은 말 속에서도 본다.
                        if (ASKING.matcher(clause).find()
                                || WITH_OTHER.matcher(after).lookingAt()
                                || NOT_SAID.matcher(near(after)).find()) {
                            return;
                        }
                        // "넣어도 변형되지 않아요"는 넣어도 된다는 말이다.
                        boolean denied =
                                FAR_DENIED.matcher(upToLink(after)).find()
                                        || (choice.negative()
                                                ? !choice.denied().isEmpty()
                                                        && (NO_HARM.matcher(rest).find()
                                                                || HARMED.matcher(within).find())
                                                : !ALLOWED.matcher(within + after).find()
                                                        && (NEGATED.matcher(near(after)).find()
                                                                || NEGATED.matcher(within).find()));
                        blocked.add(choice(key, denied ? choice.denied() : choice.means()));
                        return;
                    }
                });
        return blocked;
    }

    /** 세탁기, 건조기, 다림질처럼 써도 되는지 관리 방법에 적힌 것 */
    List<Blocked> cares(String clause) {
        List<Blocked> blocked = new ArrayList<>();
        if (ASKING.matcher(clause).find()) {
            return blocked;
        }
        for (Word care : words.cares()) {
            Matcher said = care.say().matcher(clause);
            if (!said.find()) {
                continue;
            }
            stated = true;
            String after = aboutIt(clause.substring(said.end()));
            // "돌리셔도 줄어들지 않아요"는 돌려도 된다는 말이다.
            boolean denied = NEGATED.matcher(after).find() && !ALLOWED.matcher(after).find();
            if (!denied && !USED.matcher(after).find() || NOT_SAID.matcher(near(after)).find()) {
                continue;
            }
            for (Field field : fields) {
                if (field.choice() != null) {
                    continue;
                }
                List<Boolean> written =
                        care.is()
                                .matcher(field.text())
                                .results()
                                .map(each -> isForbidden(field.text().substring(each.end())))
                                .distinct()
                                .toList();
                if (written.equals(List.of(!denied))) {
                    blocked.add(new Blocked(Reason.MISMATCH, field.name()));
                }
            }
        }
        return blocked;
    }

    /** "건조기와 다리미, 표백제는 쓰지 마세요"의 건조기. 써도 된다는 말과 안 된다는 말 가운데 먼저 나온 것이다. */
    private static boolean isForbidden(String after) {
        String sentence = CARE_END.split(after, 2)[0];
        Matcher no = NEGATED.matcher(sentence);
        Matcher yes = CARED.matcher(sentence);
        return no.find() && !(yes.find() && yes.start() < no.start());
    }

    private Blocked choice(String key, List<String> right) {
        if (right.isEmpty()) {
            return null;
        }
        return fields.stream()
                .filter(field -> key.equals(field.key()) && field.choice() != null)
                .filter(field -> !right.contains(field.choice()))
                // "바로 안 드시면 손질해서 냉동"이라고 적은 상품은 냉장이어도 얼려 두라고 할 수 있다.
                .filter(field ->
                        !key.equals("storage")
                                || fields.stream()
                                        .noneMatch(other ->
                                                other.choice() == null
                                                        && right.stream()
                                                                .anyMatch(other.text()::contains)))
                .findFirst()
                .map(field -> new Blocked(Reason.MISMATCH, field.name()))
                .orElse(null);
    }

    List<Blocked> options(String clause) {
        if (product == null || !OFFERED.matcher(clause).find()) {
            return List.of();
        }
        List<Blocked> blocked = new ArrayList<>();
        if (ONLY_ONE.matcher(clause).find() && !ASKING.matcher(clause).find()) {
            if (COLOR_TALK.matcher(clause).find()) {
                blocked.add(facts.kinds(ProductOption::color, "색상", count -> count == 1));
            } else if (SIZE_TALK.matcher(clause).find()) {
                blocked.add(facts.kinds(ProductOption::size, "파는 크기", count -> count == 1));
            }
        }
        String colors = facts.optionNames(ProductOption::color).toLowerCase(Locale.ROOT);
        if (!colors.isEmpty()) {
            for (Word color : words.colors()) {
                Matcher said = color.say().matcher(clause);
                while (said.find()) {
                    if (WEARING.matcher(betweenCommas(clause, said.end())).find()) {
                        continue;
                    }
                    stated = true;
                    if (isOffered(clause, said.end())
                            && fields.stream()
                                    .noneMatch(field -> color.is().matcher(field.text()).find())) {
                        blocked.add(new Blocked(Reason.MISMATCH, facts.nameOf("색상")));
                    }
                }
            }
        }
        Set<String> sold = facts.sizesSold();
        if (!sold.isEmpty()) {
            for (Said size : facts.sizesIn(clause)) {
                boolean worn =
                        WEARING.matcher(near(clause.substring(size.end()))).find()
                                || clause.contains("평소");
                stated |= !worn;
                if (!worn && isOffered(clause, size.end()) && !sold.contains(size.value())) {
                    blocked.add(new Blocked(Reason.MISMATCH, facts.nameOf("파는 크기")));
                }
            }
        }
        return blocked;
    }

    /** "S랑 M은 없어요"처럼 늘어놓은 뒤의 아니라는 말도 본다. "보라색도 있어서 고민 없어요"는 있다는 말이다. */
    private static boolean isOffered(String clause, int end) {
        String after = THERE.split(aboutIt(clause.substring(end)), 2)[0];
        return !ASKING.matcher(clause).find()
                && !NEGATED.matcher(after).find()
                && !NOT_SAID.matcher(after).find();
    }

    List<Blocked> stock(String clause) {
        if (product != null
                && !ASKING.matcher(clause).find()
                && EVERY.matcher(clause).find()
                && !NEGATED.matcher(clause.replaceAll("(?:상관|빠짐)\\s?없이", "")).find()
                && !isEveryInStock(clause)) {
            return List.of(new Blocked(Reason.MISMATCH, facts.nameOf("stock")));
        }
        return stockOf(clause, clause);
    }

    /** 색과 크기를 나눠 묻고 한꺼번에 답했다. 답에서 색이나 크기를 다시 말했으면 그 절에서 본다. */
    List<Blocked> stock(String asked, String answer) {
        if (product == null
                || OTHER_ONE.matcher(answer).find()
                || !facts.colorsIn(answer).isEmpty()
                || !facts.sizesIn(answer).isEmpty()) {
            return List.of();
        }
        boolean yes = YES.matcher(answer).lookingAt() && !NEGATED.matcher(answer).find();
        String claim = yes ? ASKED.matcher(asked).replaceAll("어요 ") + answer : answer;
        return stockOf(claim, asked);
    }

    /** 있다고 답한 다음에 물은 조합은 없다고 바로잡는가. "베이지는 품절이에요"처럼 묻지 않은 것을 말하면 아니다. */
    boolean takesBack(String asked, String added) {
        if (product == null) {
            return false;
        }
        Set<String> names = names(asked);
        Set<String> colors = Set.of();
        for (String part : PART_END.split(added)) {
            // "베이지는 M은 있고 L은 없어요"의 L은 베이지의 것이다. "그 조합"은 물은 것이다.
            Set<String> own = colorNames(part);
            if (!own.isEmpty() || ASKED_ONE.matcher(part).find()) {
                colors = own;
            }
            Set<String> about = names(part);
            about.addAll(colors);
            if (names.containsAll(about) && isGone(part)
                    || (!own.isEmpty() || names.containsAll(colors))
                            && isOnlyOthersLeft(asked, part)) {
                return true;
            }
        }
        return false;
    }

    /** 말한 색과 크기 */
    private Set<String> names(String text) {
        Set<String> names = colorNames(text);
        facts.sizesIn(text).forEach(size -> names.add(size.value()));
        return names;
    }

    /** 말한 색. 팔지 않는 색과 "다른"도 넣는다. */
    private Set<String> colorNames(String text) {
        Set<String> names = new HashSet<>(facts.colorsIn(text));
        words.colors().stream()
                .filter(word -> word.say().matcher(text).find())
                .filter(word -> names.stream().noneMatch(color -> word.is().matcher(color).find()))
                .map(word -> word.say().pattern())
                .toList()
                .forEach(names::add);
        if (OTHERS.matcher(text).find()) {
            names.add("다른");
        }
        return names;
    }

    private boolean isGone(String part) {
        if (STILL.matcher(part).find()) {
            return false;
        }
        return SOLD_OUT.matcher(LITTLE.matcher(part).replaceAll("")).find() && !isNotSoldOut(part)
                || NONE_OF.matcher(part)
                        .results()
                        .map(none -> none.group(1))
                        .anyMatch(
                                each -> THAT_ONE.matcher(each).matches() || !names(each).isEmpty());
    }

    private boolean isOnlyOthersLeft(String asked, String part) {
        Matcher only = ONLY.matcher(part);
        while (only.find()) {
            Matcher topic = UP_TO_TOPIC.matcher(part.substring(0, only.start()));
            if (!names(only.group(1)).isEmpty()
                    && (!topic.find() || names(asked).containsAll(names(topic.group())))) {
                return Collections.disjoint(facts.scope(part), facts.scope(asked));
            }
        }
        return false;
    }

    private static boolean isNotSoldOut(String clause) {
        return clause.contains("품절") && NEGATED.matcher(after(clause, "품절")).find()
                || clause.contains("매진") && NEGATED.matcher(after(clause, "매진")).find();
    }

    /**
     * @param about 색과 크기를 말한 글
     */
    private List<Blocked> stockOf(String clause, String about) {
        if (ASKING.matcher(clause).find()) {
            return List.of();
        }
        Matcher little = LITTLE.matcher(clause);
        boolean soldOut = SOLD_OUT.matcher(little.replaceAll("")).find();
        boolean notSoldOut = isNotSoldOut(clause);
        boolean inStock = IN_STOCK.matcher(clause).find() || little.reset().find() || notSoldOut;
        stated |= soldOut || inStock;
        if (product == null) {
            return List.of();
        }
        List<ProductOption> scope = facts.scope(about);
        boolean one = scope.size() < product.options().size();
        boolean buyable = scope.stream().anyMatch(option -> option.stock() > 0);
        inStock |= BUY_NOW.matcher(clause).find() && !RESTOCK.matcher(clause).find();
        Matcher thereIs = THERE_IS.matcher(clause);
        inStock |=
                one
                        && thereIs.find()
                        && !NOT_THERE.matcher(clause.substring(thereIs.end())).lookingAt();
        boolean wrong = soldOut && !notSoldOut ? buyable : inStock && !buyable;
        return wrong ? List.of(new Blocked(Reason.MISMATCH, facts.nameOf("stock"))) : List.of();
    }

    /** "연청은 사이즈마다 다 있어요", "네 가지 색 모두 바로 보내요", "사이즈 모두 주문 가능해요" */
    private boolean isEveryInStock(String clause) {
        Set<String> colors = facts.colorsIn(clause);
        Set<String> sizes =
                facts.sizesIn(clause).stream().map(Said::value).collect(Collectors.toSet());
        boolean bySize = !sizes.isEmpty() || SIZE_TALK.matcher(clause).find();
        if (!colors.isEmpty() && bySize) {
            return product.options().stream()
                    .filter(option -> colors.contains(option.color()))
                    .allMatch(option -> option.stock() > 0);
        }
        boolean byColor = !colors.isEmpty() || COLOR_TALK.matcher(clause).find();
        return (!byColor
                        || isEachInStock(
                                ProductOption::color,
                                color -> colors.isEmpty() || colors.contains(color)))
                && (!bySize
                        || isEachInStock(
                                ProductOption::size,
                                size -> sizes.isEmpty() || sizes.contains(sizeOf(size))));
    }

    /** 말한 색이나 크기마다 살 수 있는 조합이 하나라도 있는가. */
    private boolean isEachInStock(Function<ProductOption, String> name, Predicate<String> said) {
        return product.options().stream()
                .map(name)
                .filter(Objects::nonNull)
                .filter(said)
                .allMatch(each ->
                        product.options().stream()
                                .anyMatch(option ->
                                        each.equals(name.apply(option)) && option.stock() > 0));
    }

    private static String after(String clause, String word) {
        return near(clause.substring(clause.indexOf(word) + word.length()));
    }

    private static boolean isClaimed(String clause, String after) {
        String rest = aboutIt(after);
        // "일본에서 만든 거라면 믿으시죠"도 일본에서 만들었다는 말이다.
        String near = near(rest).replaceFirst("라면\\s$", "");
        return !ASKING.matcher(clause).find()
                && !NEGATED.matcher(near).find()
                && !FAR_DENIED.matcher(upToLink(rest)).find()
                && !NOT_SAID.matcher(near).find();
    }

    /** 다른 이야기로 이어지기 전까지 */
    private static String upToLink(String after) {
        Matcher linked = LINKED.matcher(after);
        return linked.find() ? after.substring(0, linked.end()) : after;
    }
}
