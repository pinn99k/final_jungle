package com.tcomuse.ailine;

import static com.tcomuse.ailine.ProductFacts.isShoeSize;
import static com.tcomuse.ailine.ProductFacts.sizeOf;
import static com.tcomuse.ailine.Wording.CLAUSE_END;
import static com.tcomuse.ailine.Wording.JOSA;
import static com.tcomuse.ailine.Wording.LETTER_SIZE;
import static com.tcomuse.ailine.Wording.NEAR;
import static com.tcomuse.ailine.Wording.THERE_IS;
import static com.tcomuse.ailine.Wording.near;

import com.tcomuse.ailine.FactWords.Word;
import com.tcomuse.ailine.LineResult.Reason;
import com.tcomuse.ailine.Measure.Unit;
import com.tcomuse.ailine.ProductFacts.Blocked;
import com.tcomuse.ailine.ProductFacts.Field;
import com.tcomuse.ailine.ProductFacts.Said;
import com.tcomuse.product.ProductEvidence;
import com.tcomuse.product.ProductOption;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 말한 수가 상품 정보에 적힌 수, 적힌 수로 계산한 값, 재고와 맞는지 본다. */
final class NumberCheck {

    /**
     * 말한 수보다 적다거나 많다는 말
     *
     * @param even 그 수와 같아도 맞는가. "이하"와 "이상"이다
     */
    private record Range(boolean below, boolean even) {

        static Range read(String after) {
            for (Pattern each : List.of(BELOW, ABOVE)) {
                Matcher found = each.matcher(after);
                if (found.lookingAt()) {
                    boolean below = each == BELOW;
                    boolean even = found.group("even") != null;
                    Matcher denied = RANGE_DENIED.matcher(after.substring(found.end()));
                    // "45,000원 이상은 아니에요"면 45,000원도 아니다. "이상은 안 돼요"는 거기까지는 된다는 말일 수 있다.
                    return denied.find()
                            ? new Range(!below, !even || denied.group("not") == null)
                            : new Range(below, even);
                }
            }
            return null;
        }

        boolean holds(BigDecimal real, BigDecimal said) {
            int over = real.compareTo(said);
            return over == 0 ? even : below == over < 0;
        }
    }

    /** 상품 정보에 적힌 수와 그 칸. */
    private record Known(
            Field field, Measure measure, boolean discount, String before, String after) {}

    private static final Pattern PHONE = Pattern.compile("[0-9]{2,4}-[0-9]{3,4}(?:-[0-9]{4})?");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?~…]\\s+");

    // 수와 아니라는 말 사이에 올 수 있는 것. "5만 원짜리는 아니에요", "세 팩인 게 아니라"
    private static final String ATTACHED =
            "^(?:\\s|정도|쯤|짜리|까지|사이즈|크기|인\\s*(?:게|건|것[은이])|대(?=[는은가])|으?로는|[이가은는도을를])*+";

    /**
     * 바로 앞의 수가 아니라는 말. "5만 원이면 부담 없죠"처럼 다른 것을 아니라고 하면 그 수를 말한 것이다. "다른 데서는 5만 원에 못 드려요"도 5만 원이라는
     * 말이다.
     */
    private static final Pattern NUMBER_DENIED =
            Pattern.compile(
                    ATTACHED
                            + "(?:절대\\s*|전혀\\s*|결코\\s*)?(?:아니(?!면|냐|겠)|아녜|아닌(?!가|지)|아닙|아님|아닐|말고|대신|제외|빼고|없|안\\s*(?:돼|되|된|됩|나|하|해|맞)"
                            + "|에[는서]*\\s*안\\s*(?:돼|되|된|됩|맞))");

    /** 바로 앞의 수를 묻거나, 물은 것을 옮기는 말. "5만 원이냐고 물어보셨는데". "5만 원 맞나 싶죠"는 묻는 말이 아니다. */
    private static final Pattern NUMBER_ASKED =
            Pattern.compile(
                    ATTACHED
                            + "(?:인가(?!\\s*싶)|일까|이?냐|인지(?!라)|아니냐|아닌가|아닌지|맞(?:냐|나(?!\\s*싶)|는지)|물어|물으|여쭤|궁금|찾으[시셨]|찾는|원하시|문의\\s*(?:하신|주신|주셨))");

    // 물은 뒤에 그렇다고 하는 말. "5만 원이냐고요? 네, 맞아요"는 5만 원이라는 말이다.
    private static final Pattern AFFIRMED =
            Pattern.compile(
                    "(?<![가-힣])(?:네|예|넵|그럼요)(?=[\\s,.!]|$)(?![\\s,.]*아니)|(?:물론|당연)(?!.{0,3}아니)|맞아|맞습|그렇습");
    private static final Pattern ONLY_ASKED =
            Pattern.compile(ATTACHED + "(?:요|에요|예요|인가요|입니까|맞(?:아요|나요|습니까))?\\s*\\?+");
    // "2리터 생수 한 병보다 무거워요"의 2리터는 다른 물건의 것이다.
    private static final Pattern OTHER_THING =
            Pattern.compile("^(?:짜리)?\\s*[가-힣]{1,6}\\s*(?:한\\s*[가-힣]{1,2})?\\s*(?:보다|만\\s*[한큼])");

    private static final Pattern ONLY = Pattern.compile("^\\s*밖에\\s*안?");
    private static final Pattern DISCOUNT =
            Pattern.compile(
                    "\\s*(?:정도|넘게|이상|초과|이하|미만|가까이|나|이나|씩|을|를|이|가|은|는)?\\s*(?:추가\\s*|특별\\s*|더\\s*)?(?:할인|세일|dc|깎|저렴|싸[게요다지]|싼|쌉|빼|뺀|뺐|빠[져진지]|내린|내려|내렸|낮|덜|다운|떨어|아끼|아낄|이득)");
    private static final Pattern DISCOUNTED = Pattern.compile("(?:할인|세일|쿠폰)(?:이|은|가|율은|율이)?\\s*$");
    private static final Pattern PRICE_TALK = Pattern.compile("가격|판매가|상품가|(?<!반)값(?!어치)");
    private static final Pattern BAND = Pattern.compile("\\s*대(?=$|[\\s,.!?]|예|에|로|의|니|라|인|이|면|입)");
    // 그 수와 같아도 맞는 말은 even으로 묶는다. "5만 원 이하"는 5만 원도 맞고, "5만 원 미만"은 틀리다.
    private static final Pattern BELOW =
            Pattern.compile(
                    "\\s*(?:까지)?(?:[도이가은는을를]\\s*)?(?:(?:조금|살짝|약간|좀)\\s*)?(?:(?<even>안\\s*넘|이하|아래|안쪽|이내|(?:넘기?|초과(?:하|되))지[는도]?\\s*않|밑)|안\\s*(?:되|돼|하|해|나가)|(?:하|되|나가)지[는도]?\\s*않|보다\\s*(?:더\\s*|훨씬\\s*|조금\\s*|살짝\\s*|좀\\s*)*(?:싸|싼|저렴|낮|적|가벼|가볍|작|짧|얇)|채\\s*안|미만)");
    private static final Pattern ABOVE =
            Pattern.compile(
                    "\\s*(?:[도이가은는을를]\\s*)?(?:(?:조금|살짝|약간|좀|훌쩍)\\s*)?(?:(?<even>이상)|넘|초과|보다\\s*(?:더\\s*|훨씬\\s*|조금\\s*|살짝\\s*|좀\\s*)*(?:비싸|높|많|무거|무겁|크|커|길|두꺼|두껍))");

    /** "이하는 아니에요", "미만으로는 못 드려요", "비싸지 않아요"처럼 많거나 적다는 말을 뒤집는 말 */
    private static final Pattern RANGE_DENIED =
            Pattern.compile(
                    "^(?:하|되)?지[는도]?\\s*않|^(?:는\\s*(?:건|게|것[은이])\\s*)?(?:으로|로|에)?[이은는도서]*\\s*(?:절대\\s*|전혀\\s*|결코\\s*)?(?:(?<not>아니(?!면|냐|겠)|아녜|아닙|아님)|없|안\\s|못)");

    /** "10kg이 넘으면 휘어요", "30도 넘는 물에는 빨지 마세요"처럼 그 수까지는 괜찮다고 알려 주는 말. "넘으니 놓치지 마세요"는 아니다. */
    private static final Pattern WARNED =
            Pattern.compile(
                    "^(?:[으하되우]?면(?!서)|(?:[는은운게]|[하되][는게]|해서|[기하]지)(?:(?!걱정|부담|놓치|망설|고민|염려|[니고]\\s|(?<!에)서\\s|니까|는데|지만)[^.!?])*?(?:마세요|마시|말아|피하|피해|삼가|금물|안\\s*(?:되|돼|됩)|안\\s*[가-힣]+\\s*게\\s*좋))");

    private static final Pattern PAST = Pattern.compile("^\\s*(?:[이을를]\\s*)?넘(?:어서|어|으면|는|긴)");

    // "30도 아래 물"은 30도가 아니라 그 아래여서, "60도 아래"라고 하면 틀린다.
    private static final Pattern LIMIT = Pattern.compile("\\s*(?:아래|이하|미만|이상|초과|이내|넘)");
    private static final Pattern ABOUT = Pattern.compile("\\s*(?:정도|쯤|가량|남짓|내외)");
    private static final Pattern ABOUT_BEFORE = Pattern.compile("(?:약|대략|거의)\\s*$");
    private static final Pattern WAITING =
            Pattern.compile("방송|시작|기다|잠시|잠깐|이따|있다가|남았|뒤에|후에|마감|쉬|종료|함께|만나|퀴즈|채팅|댓글");
    // "낮 12시 전에 주문하시면 오늘 보내요"
    private static final Pattern ORDERING = Pattern.compile("주문|결제|발송|출발|출고|보내");
    private static final Pattern GONE =
            Pattern.compile("까지\\s*(?:다\\s*|모두\\s*)?(?:나갔|팔렸)|도\\s*(?:안\\s*남|남지\\s*않)");
    // "열 시간 틀면"
    private static final Pattern SUPPOSED = Pattern.compile("\\s*(?:틀|켜|쓰|돌리)[가-힣]{0,3}면");
    private static final Pattern PAIRED = Pattern.compile("켤레|양쪽|양\\s*발|(?:두|2)\\s*(?:짝|쪽)");
    private static final Pattern HALF = Pattern.compile("(?:한|1)\\s*(?:짝|쪽)");
    private static final Pattern FOR_ONE =
            Pattern.compile("(?:한|1)\\s*[가-힣]{1,3}(?:에|당)\\s*(?:약\\s*)?$|(?:하나|개|장|알)당\\s*$");
    private static final Pattern MORE = Pattern.compile("더|덤|추가|증정|서비스");
    private static final Pattern GREETING = Pattern.compile("지내|뵙|뵈|만나|인사|오랜만|방송|다시\\s*올|돌아");
    // "두 상자 담으시면"의 두 상자. "열 개 들었으니 담으세요"의 열 개는 상품의 사실이다.
    private static final Pattern BUYING =
            Pattern.compile(
                    "^[\\s을를만씩도]*(?:이나\\s*)?(?:[가-힣]{1,3}\\s)?(?:드시는|드셔|쓰시는|사시|사면|사실|담으|담아|주문|구매|골라|고르|묶어)");
    private static final Pattern CHATTING = Pattern.compile("질문|댓글|채팅|말씀");

    /** 판매 기록과 덤. 세는 말이어도 상품 정보에 있어야 한다. */
    private static final Pattern PROMISED =
            Pattern.compile(
                    "팔렸|팔린|팔았|판매\\s*(?:됐|된|돼|되었|량)|리뷰|후기|덤으로|사은품|증정|(?:같이|함께|더)\\s*(?:[가-힣]{1,3}\\s*)?드[려립릴]");

    // "색은 카키 하나뿐이에요"
    private static final Pattern DIMENSION =
            Pattern.compile("둘레|허리|가슴|엉덩이|가로|세로|높이|너비|총장|기장|지름|굽|어깨|소매");
    // "1센티 깊이라"의 깊이
    private static final Pattern NAME_AFTER =
            Pattern.compile("^\\s*(?:의\\s*)?(깊이|길이|높이|두께|너비|폭|간격|지름|굵기)");
    private static final Pattern BY_CARD = Pattern.compile("카드|쿠폰|적립금|회원");
    private static final Pattern FROM_AMOUNT =
            Pattern.compile("배송|이상\\s*(?:구매|사|주문|결제)|넘게\\s*(?:구매|사|주문|결제)");
    // 계산한 값이라는 말
    private static final Pattern SUMMED = Pattern.compile("합쳐|합치|합하|합해|해서|더하|더해|모두|전부|총|다\\s");
    private static final Pattern APART =
            Pattern.compile("^\\s*(?:정도|쯤|씩|을|를|이|만큼)?\\s*(?:더\\s|차이|커|크|길|늘|작|짧|넓|덜)");
    private static final Pattern MINUS = Pattern.compile("빼|뺀|뺐|빠[져진]|할인|깎|내려|내린|덜");
    private static final Pattern WIDENED = Pattern.compile("늘[리려어]|열[면어]|펼[치쳐친]|펴면|풀면|확장");
    private static final Pattern FAR_AWAY = Pattern.compile("제주|도서|산간|섬");
    // "3,000원"의 쉼표에서는 나누지 않는다.
    private static final Pattern COST_END = Pattern.compile(",(?![0-9])|[.\\n/;]|원(?=\\s|,)");

    /** 무료라는 글을 나눈다. "5만 원 이상 구매 시, 무료 배송"과 "무료 배송. 단, 5만 원 이상"은 한 글이다. */
    private static final Pattern FREE_END =
            Pattern.compile(
                    "(?:(?<![시면때우단]|이상),(?![0-9])|[./;]|(?<!이상)\\n)(?!\\s*단[\\s,]|[^.\\n]*적용)");

    /** "5만 원 이상", "두 개 사시면"처럼 무료인 조건 */
    private static final Pattern FREE_FROM =
            Pattern.compile(
                    "\\s*(?:어치\\s*)?(?:[이을를]\\s*)?(?:(?:함께|같이|한\\s*번에)\\s*)?(?:(?<over>넘|초과)|이상|부터|만|구매|주문|결제|사[면시]|담)");

    /** 금액이나 개수 조건을 뺀 나머지에 다른 조건이 없다. "부산은 4만 원 이상 무료 배송"에는 부산이 남는다. */
    private static final Pattern NO_OTHER_CONDITION =
            Pattern.compile(
                    "(?:[\\s().,:!~]|[0-9,]+원|배송비|배송료|배송|택배비|무료|유료|기본|단|총|합계|금액|상품|제품|전국|전|모든|모두|결제|구매|주문|사셔도|사도|하셔도|해도|하시면|하면|으시면|으면|시면|면|하신|하실|시|경우|때|이상|에는|에|으로|로|입니다|이에요|예요|이죠|해|드려요|드립니다|보내|적용|돼요|됩니다|[은는이가도을를])*+");

    private static final Pattern RETURNED = Pattern.compile("교환|반품|왕복");

    /** "5만 원부터 무료 배송", "5만 원 주문하시면"의 5만 원 뒤. "3,000원 주문 시 결제"는 배송비다. "이상"은 {@link Range}가 읽는다. */
    private static final Pattern FREE_ORDER =
            Pattern.compile(
                    "\\s*(?:어치\\s*)?(?:[이을를]\\s*)?(?:(?:부터|구매|주문|결제|사[면시]|담)[^0-9./;\\n]*무료|(?:구매|주문|사[면시]|담)[가-힣\\s]*(?:시,|면\\s*$))");

    private static final Pattern NOT_FREE =
            Pattern.compile(
                    "이상|기준|회원|첫\\s*(?:구매|주문)|(?:교환|반품).*무료|무료\\s*(?:교환|반품)|무료.*(?:아니|아닙|아닌|아님|없(?!이)|않|안\\s*(?:되|돼|됩|해)|불가|제외|못)");
    private static final Pattern WITH_DELIVERY =
            Pattern.compile("(?:배송비|배송료|설치비|설치까지)[^.!?]*(?:합|더하|더해|포함|까지|붙)");

    /** 상품 하나에 몇 개가 들었는지 적는 칸 */
    private static final Set<String> CONTENTS = Set.of("contents", "pieceSize");

    private static final Pattern REGULAR_PRICE = Pattern.compile("정가|정상가|소비자가|원래|원가|기존|평소");
    // "100g에 4,000원꼴"의 100g
    private static final Pattern REGULAR_TALK =
            Pattern.compile("정가|정상가|소비자가|원래|원가|기존|평소|하던|이던|였|었|따로|각각|낱|에서|보다|할인|깎|빼");
    private static final Pattern PER_UNIT = Pattern.compile("\\s*(?:당|에|이면|면|으로|기준|은|는)");
    private static final Pattern APART_PRICE = Pattern.compile("따로|낱장|낱개|각각\\s*사");
    private static final Pattern IN_TOTAL =
            Pattern.compile("(?:전부|총|모두|통틀어|합쳐|합치|합하|합해|더하)[^0-9]*$");
    private static final Pattern IN_SUM = Pattern.compile("합|더하|더해|포함");
    private static final Pattern ROUGHLY = Pattern.compile("\\s*(?:정도|쯤|가량|남짓|내외|꼴|셈)");
    // "두 세트 사시면 총 29,800원"의 두 세트와 29,800원 사이
    private static final Pattern UP_TO_SUM =
            Pattern.compile(
                    "(?:[\\s,:)]|이니까|니까|이면|으로|에|당|의|마다|면|를|을|은|는|이|가|로|씩|만|짜리|다\\s[가-힣]{1,4}(?:도|면)|다\\s"
                            + "|(?:사시|사|주문하시|구매하시|담으시|고르시|하시|가져가시|묶으시)(?:면|는)|[하사]셔도|해도"
                            + "|합쳐서?|합치면|합하면|합해서?|해서|하면|전부|총|모두|딱|단돈|겨우|약|대략|기준|가격|값|무게|그러니까|그럼|치면|따지면|나누면|계산하면|보면)*+");
    private static final Pattern STOCK_FILLER =
            Pattern.compile(
                    "사이즈|색상|컬러|색|마지막|아직|지금|이제|현재|남은|각각|딱|약|거의|재고|총|모두|합쳐서?|합치면|둘\\s*다|이랑|랑|하고|그리고|으로|[은는이가을를로도만의와과한호에,\\s]|mm|네,");
    private static final Pattern STILL = Pattern.compile("(?:아직|현재|지금)(?:도|은)?\\s*$");
    private static final Pattern EACH = Pattern.compile("각각|씩");
    private static final Pattern LEFT =
            Pattern.compile("남았|남아|재고|한정|(?:보낼|고르실|사실|담으실)\\s*수|준비(?:돼|되|했)");
    private static final Pattern SIZE_LINE =
            Pattern.compile(
                    "\\n|;|[,/·]\\s*(?=(?:(?:xs|s|m|l|xl|2xl|3xl|free)(?![a-z0-9])|슈퍼\\s?싱글|싱글|더블|퀸|킹))");
    private static final Pattern STARTING_SIZE =
            Pattern.compile("\\s*([a-z0-9]{1,4}|슈퍼\\s?싱글|싱글|더블|퀸|킹)(?:\\s*사이즈)?(?=[\\s:：(])");

    private final FactWords words;
    private final ProductFacts facts;
    private final ProductEvidence product;
    private final List<Field> fields;
    private final Set<String> cited;
    private final Set<String> sizesSaid;
    private final String text;
    private final List<Measure> read;
    private final List<Known> known = new ArrayList<>();
    private final Sums sums;
    private boolean stated;

    /**
     * @param cited AI가 근거로 댄 이름
     */
    NumberCheck(FactWords words, ProductFacts facts, Set<String> cited, String text) {
        this.words = words;
        this.facts = facts;
        this.product = facts.product();
        this.fields = facts.fields();
        this.cited = cited;
        this.text = text;
        this.read = Measure.read(text);
        this.sizesSaid = facts.sizesIn(text).stream().map(Said::value).collect(Collectors.toSet());
        fields.forEach(this::readNumbers);
        this.sums = product == null ? null : sums();
    }

    boolean stated() {
        return stated;
    }

    private Sums sums() {
        return new Sums(
                fields.stream()
                        .filter(field ->
                                field.key() == null
                                        ? field.name().equals(facts.nameOf("name"))
                                        : CONTENTS.contains(field.key()))
                        .map(Field::text)
                        .toList(),
                fields.stream().map(Field::text).toList(),
                product.price(),
                regularPrice());
    }

    /** 정가. 적혀 있지 않으면 "따로 사면 26,000원"처럼 더 비싸게 적힌 값이다. */
    private BigDecimal regularPrice() {
        List<Measure> prices =
                known.stream().map(Known::measure).filter(each -> each.unit() == Unit.WON).toList();
        return prices.stream()
                .filter(each -> REGULAR_PRICE.matcher(each.of()).find())
                .findFirst()
                .or(() ->
                        fields.stream()
                                .filter(field -> APART_PRICE.matcher(field.text()).find())
                                .flatMap(field -> Measure.read(field.text()).stream())
                                .filter(each ->
                                        each.unit() == Unit.WON
                                                && each.value()
                                                                .compareTo(
                                                                        BigDecimal.valueOf(
                                                                                product.price()))
                                                        > 0)
                                .findFirst())
                .map(Measure::value)
                .orElse(null);
    }

    private void readNumbers(Field field) {
        for (String line : SIZE_LINE.split(PHONE.matcher(field.text()).replaceAll(" "))) {
            Matcher start = STARTING_SIZE.matcher(line);
            // "M은 가슴둘레가 106cm"를 L의 줄과 견주지 않는다.
            if (!sizesSaid.isEmpty()
                    && start.lookingAt()
                    && facts.sizesSold().contains(sizeOf(start.group(1)))
                    && !sizesSaid.contains(sizeOf(start.group(1)))) {
                continue;
            }
            for (Measure each : Measure.read(line)) {
                known.add(
                        new Known(
                                field,
                                each,
                                isDiscount(line, each),
                                line.substring(0, each.start()),
                                near(line.substring(each.end()))));
            }
        }
    }

    private static boolean isDiscount(String line, Measure measure) {
        return (measure.unit() == Unit.PERCENT || measure.unit() == Unit.WON)
                && (DISCOUNT.matcher(line.substring(measure.end())).lookingAt()
                        || DISCOUNTED.matcher(line.substring(0, measure.start())).find());
    }

    List<Blocked> numbers() {
        List<Blocked> blocked = new ArrayList<>();
        for (Measure each : read) {
            Measure said = resolve(each);
            // "400g밖에 안 돼요"는 400g이 맞다는 말이다.
            String after = near(ONLY.matcher(text.substring(said.end())).replaceFirst(""));
            if (isWarned(text.substring(said.end()))) {
                after = " 이상";
            }
            if (said.unit() == Unit.CLOCK) {
                // "2시 넘어서"는 "2시 이후"다.
                after = PAST.matcher(after).replaceFirst("");
            }
            boolean below = BELOW.matcher(after).lookingAt();
            if (isFree(said)
                    || isOnlyAsked(said, after)
                    || said.unit() != null
                            && !said.unit().counts
                            && said.unit() != Unit.WON
                            && OTHER_THING.matcher(after).find()
                    || !below && isDenied(said, after)) {
                stated |= said.unit() != null && !said.unit().counts && !isFree(said);
                continue;
            }
            blocked.add(number(said, after));
        }
        return blocked;
    }

    private static boolean isWarned(String after) {
        Matcher above = ABOVE.matcher(after);
        return above.lookingAt() && WARNED.matcher(after.substring(above.end())).find();
    }

    /** "4만 원 빼고 드려요"의 '빼고'는 4만 원이 아니라는 말이 아니다. */
    private boolean isDenied(Measure said, String after) {
        String rest = isDiscount(text, said) ? DISCOUNT.matcher(after).replaceFirst("") : after;
        return NUMBER_DENIED.matcher(rest).find();
    }

    /** 묻기만 하고 답하지 않았다. "5만 원 어때요?"는 값을 말한 것이다. */
    private boolean isOnlyAsked(Measure said, String after) {
        if (!ONLY_ASKED.matcher(after).find() && !NUMBER_ASKED.matcher(after).find()) {
            return false;
        }
        int next =
                read.stream()
                        .mapToInt(Measure::start)
                        .filter(start -> start >= said.end())
                        .findFirst()
                        .orElse(text.length());
        return !AFFIRMED.matcher(text.substring(said.end(), next)).find();
    }

    private Measure resolve(Measure said) {
        // "250도 있어요"의 250은 온도가 아니라 신발의 크기다.
        if (said.unit() == Unit.TEMPERATURE && facts.sellsShoeSizes() && isShoeSize(said)) {
            return said.as(null);
        }
        // "허리둘레 70이에요"는 센티미터다.
        if (said.unit() == null
                && DIMENSION.matcher(said.of()).find()
                && !(facts.sellsShoeSizes() && isShoeSize(said))
                && known.stream().anyMatch(each -> each.measure.unit() == Unit.LENGTH)) {
            return Measure.of(Unit.LENGTH, said);
        }
        // "만든 날부터 두 달"과 "60일"
        if (said.unit() == Unit.MONTHS
                && known.stream().noneMatch(each -> each.measure.unit() == Unit.MONTHS)
                && known.stream().anyMatch(each -> each.measure.unit() == Unit.DAYS)) {
            return new Measure(
                    Unit.DAYS,
                    said.value().multiply(new BigDecimal("30")),
                    said.written(),
                    said.of(),
                    said.start(),
                    said.end());
        }
        if (said.unit() != Unit.MILLI) {
            return said;
        }
        Measure length = said.as(Unit.LENGTH);
        return known.stream()
                                .noneMatch(each ->
                                        each.measure.unit() == Unit.LENGTH
                                                && each.measure.sameAs(length))
                        && known.stream().anyMatch(each -> each.measure.unit() == Unit.VOLUME)
                ? said.as(Unit.VOLUME)
                : length;
    }

    /** "3분 뒤에 시작해요", "두 벌 사시면"은 상품의 사실이 아니다. */
    private boolean isFree(Measure said) {
        String clause = clauseAround(said);
        // "24시간 내내", "일 년 내내"는 늘 그렇다는 말이다.
        if ((said.unit() == Unit.MINUTES && said.value().intValue() == 24 * 60
                        || said.unit() == Unit.MONTHS && said.value().intValue() == 12)
                && text.substring(said.end()).stripLeading().startsWith("내내")) {
            return !isCited(said.unit());
        }
        if (said.unit() == Unit.DATE) {
            return known.stream().noneMatch(each -> each.measure.unit() == Unit.DATE);
        }
        if (said.unit() == Unit.CLOCK) {
            // "두 시에 다시 올게요"는 방송 이야기다.
            return known.stream().noneMatch(each -> each.measure.unit() == Unit.CLOCK)
                    || !ORDERING.matcher(clause).find();
        }
        if (said.unit() == Unit.MINUTES
                && SUPPOSED.matcher(text.substring(said.end())).lookingAt()) {
            return true;
        }
        if (said.unit() == Unit.MINUTES) {
            // 근거로 댄 칸에 시간이 있으면 방송 이야기가 아니다.
            return WAITING.matcher(clause).find() && !isCited(Unit.MINUTES);
        }
        if ((said.unit() == Unit.WEIGHT || said.unit() == Unit.VOLUME)
                && said.written().toPlainString().matches("10*")
                && PER_UNIT.matcher(text.substring(said.end())).lookingAt()
                // "무게는 100g이면 가볍죠"의 100g은 말한 것이다.
                && read.stream().anyMatch(each -> each.start() > said.end())) {
            return true;
        }
        if (said.unit() == Unit.DAYS && GREETING.matcher(clause).find()) {
            return true;
        }
        // "마지막 한 켤레까지 나갔어요", "한 켤레도 안 남았어요"는 다 팔렸다는 말이다.
        if (said.written().compareTo(BigDecimal.ONE) == 0
                && GONE.matcher(text.substring(said.end())).lookingAt()) {
            return true;
        }
        return isCount(said, clause)
                && (BUYING.matcher(text.substring(said.end())).find()
                        || CHATTING.matcher(clause).find())
                && !LEFT.matcher(clause).find();
    }

    /** 상품의 사실인지 알 수 없어, 상품 정보와 부딪칠 때만 막는 수. */
    private static boolean isCount(Measure said, String clause) {
        return said.unit() != null && said.unit().counts && !PROMISED.matcher(clause).find();
    }

    private String clauseAround(Measure said) {
        int from = 0;
        Matcher end = CLAUSE_END.matcher(text);
        while (end.find()) {
            if (end.start() >= said.end()) {
                return text.substring(from, end.start());
            }
            if (end.end() <= said.start()) {
                from = end.end();
            }
        }
        return text.substring(from);
    }

    private Blocked number(Measure said, String after) {
        Unit unit = said.unit();
        String clause = clauseAround(said);
        if (unit == null && isStockOfOption(said, clause)) {
            return left(said, after, clause);
        }
        if (unit != null
                && unit.counts
                && (LEFT.matcher(clause).find()
                                && !PROMISED.matcher(clause).find()
                                && Sums.WHOLE.contains(unit)
                        || isStockOfOption(said, clause))) {
            return left(said, after, clause);
        }
        if (unit == Unit.KIND && product != null) {
            Blocked kinds = facts.kinds(clause, count -> fitsCount(count, said, after));
            if (kinds != null) {
                return kinds;
            }
        }
        if (unit == Unit.WON
                && product != null
                && WITH_DELIVERY.matcher(textBefore(said, each -> false)).find()
                && IN_SUM.matcher(textBefore(said, each -> each.unit() == unit)).find()) {
            return withDelivery(said, after);
        }
        Range range = Range.read(after);
        // "45,000원 미만"은 45,000원이면 틀리다.
        boolean apart = range != null && !range.even();
        if (isPriceOfOne(said, after)) {
            stated = true;
            return null;
        }
        if (isMadeOfSaid(said, after)
                || isPriceByCard(said, clause)
                || isPairOf(said)
                || isHalfOrWidened(said)
                || isDifferenceOfSizes(said, after)
                || isPriceOfMany(said)
                || isProductOfSaid(said)
                || isWithBonus(said)) {
            stated = true;
            return apart ? wrongRange(said) : null;
        }
        boolean discount = isDiscount(text, said);
        if (unit != null && sums != null) {
            BigDecimal sum = discount ? sums.discount(unit) : sums.of(unit, countBefore(said));
            if (sum != null && fitsSum(sum, said, after)) {
                stated = true;
                return null;
            }
            if (apart && sum != null && sum.compareTo(said.value()) == 0) {
                stated = true;
                return wrongRange(said);
            }
            Blocked wrong = discount ? null : wrongSum(said, after, sum);
            if (wrong != null) {
                return wrong;
            }
        }
        List<Known> same =
                known.stream()
                        .filter(each ->
                                each.discount == discount
                                        && (unit == null
                                                || each.measure.unit() == unit
                                                || each.measure.unit() == null && !isLabel(each)))
                        .toList();
        // 근거로 댄 칸에 같은 단위의 수가 있으면 다른 칸의 비슷한 이름과 견주지 않는다.
        List<Known> citedOnly =
                same.stream().filter(each -> cited.contains(each.field.name())).toList();
        List<Known> named = named(citedOnly.isEmpty() ? same : citedOnly, said);
        if (unit == null) {
            // 단위가 없으면 무엇의 수인지 알 때만 견준다.
            return named.isEmpty() || anyFits(named, said, after)
                    ? null
                    : new Blocked(Reason.MISMATCH, named.getFirst().field.name());
        }
        if (isCount(said, clause) && isBase(said) && (sums == null || !sums.isUnlike(said))) {
            // "두 세트에 29,800원"의 두 세트는 세는 단위다. 29,800원이 두 세트의 값인지는 그 수에서 본다.
            return null;
        }
        stated |= !isCount(said, clause);
        // "10만 원도 안 해요"를 할인 금액이나 배송비와 견주면 언제나 맞다.
        if (unit == Unit.WON
                && !discount
                && named.isEmpty()
                && (PRICE_TALK.matcher(clause).find()
                        || range != null
                        || BAND.matcher(after).lookingAt())
                && !WITH_DELIVERY.matcher(clause).find()
                && !FROM_AMOUNT.matcher(clause).find()) {
            named = same.stream().filter(each -> each.field.name().endsWith(".price")).toList();
        }
        if (!named.isEmpty()) {
            return anyFits(named, said, after)
                    ? null
                    : new Blocked(Reason.MISMATCH, named.getFirst().field.name());
        }
        if (unit == Unit.WON
                && product != null
                && !REGULAR_TALK.matcher(text).find()
                && isRegularPrice(said)
                && read.stream()
                        .noneMatch(each -> each.sameAs(Measure.of(Unit.WON, product.price())))) {
            // 파는 값은 말하지 않고 정가만 말했다.
            return new Blocked(Reason.MISMATCH, facts.nameOf("price"));
        }
        if (anyFits(same, said, after) || isCountOfOptions(said, after)) {
            return null;
        }
        if (isCount(said, clause)
                && said.written().compareTo(BigDecimal.ONE) == 0
                && (said.of().isEmpty() || unit == Unit.BOX || unit == Unit.SET)) {
            return null;
        }
        return same.stream()
                .filter(each -> each.measure.unit() == unit)
                .findFirst()
                .map(each -> new Blocked(Reason.MISMATCH, each.field.name()))
                .orElse(isCount(said, clause) ? null : new Blocked(Reason.UNSUPPORTED, null));
    }

    /** 계산한 값이 말한 수와 같은데 그보다 적다거나 많다고 했다. */
    private Blocked wrongRange(Measure said) {
        return product != null && (said.unit() == Unit.WON || isDiscount(text, said))
                ? new Blocked(Reason.MISMATCH, facts.nameOf("price"))
                : known.stream()
                        .filter(each -> each.measure.unit() == said.unit())
                        .findFirst()
                        .map(each -> new Blocked(Reason.MISMATCH, each.field.name()))
                        .orElse(new Blocked(Reason.UNSUPPORTED, null));
    }

    /** "두 묶음이면 여섯 장" */
    private boolean isSumOf(Measure count, Measure said) {
        BigDecimal sum = sums == null ? null : sums.of(said.unit(), count);
        return sum != null && sum.compareTo(said.value()) == 0;
    }

    /** "워치 2"나 "SG-L200"의 수는 이름의 한 부분이고, "3자리 비밀번호"의 3은 다른 것을 센 수다. */
    private boolean isLabel(Known known) {
        Field field = known.field;
        return "modelName".equals(field.key())
                || product != null && field.name().equals(facts.nameOf("name"))
                || known.after.matches("[가-힣].*");
    }

    /** 바로 뒤의 다른 수가 이것의 값인가. "한 알이 30g" */
    private boolean isBase(Measure said) {
        return read.stream()
                .anyMatch(each ->
                        each.start() >= said.end()
                                && each.unit() != null
                                && each.unit() != said.unit()
                                // "다섯 봉지 한 세트"의 다섯은 견줘야 한다.
                                && (said.written().compareTo(BigDecimal.ONE) == 0
                                        || !each.unit().counts
                                        || isSumOf(said, each))
                                && UP_TO_SUM
                                        .matcher(text.substring(said.end(), each.start()))
                                        .matches());
    }

    /** 이 수의 이름이 적힌 것. "돼지고기는 국산으로 28%"처럼 떨어져 있으면 가장 가까운 이름을 본다. */
    private List<Known> named(List<Known> same, Measure said) {
        List<Known> next =
                said.of().isEmpty()
                        ? List.of()
                        : same.stream().filter(each -> isSameName(each.measure, said)).toList();
        if (next.isEmpty()) {
            Matcher name = NAME_AFTER.matcher(text.substring(said.end()));
            if (name.find()) {
                next =
                        same.stream()
                                .filter(each -> each.measure.of().contains(name.group(1)))
                                .toList();
            }
        }
        // "블루투스 버전은 5.0"처럼 단위가 없으면 소수일 때만 멀리 있는 이름을 찾는다.
        boolean version = said.unit() == null && said.written().scale() > 0;
        if (!next.isEmpty()
                || said.unit() != Unit.PERCENT && said.unit() != Unit.LENGTH && !version) {
            return next;
        }
        String before = textBefore(said, each -> each.unit() == said.unit());
        int nearest = same.stream().mapToInt(each -> lastName(before, each)).max().orElse(-1);
        return nearest < 0
                ? List.of()
                : same.stream().filter(each -> lastName(before, each) == nearest).toList();
    }

    private static int lastName(String text, Known known) {
        String name = JOSA.matcher(known.measure.of()).replaceFirst("");
        if (name.length() != 1) {
            return name.isEmpty() ? -1 : text.lastIndexOf(name);
        }
        // 한 글자 이름은 다른 말 속에 들어 있기 쉽다. "울이 절반, 그러니까 50%"의 울이다.
        Matcher alone = Pattern.compile("(?<![가-힣])" + name + "(?=[은는이가을를도]|\\s)").matcher(text);
        int last = -1;
        while (alone.find()) {
            last = alone.start();
        }
        return last;
    }

    /** 같은 문장에서 이 수의 앞. 고른 수가 있으면 그 뒤부터다. */
    private String textBefore(Measure said, Predicate<Measure> from) {
        int start = 0;
        for (Matcher end = SENTENCE_END.matcher(text); end.find() && end.end() <= said.start(); ) {
            start = end.end();
        }
        for (Measure each : read) {
            if (each.end() <= said.start() && each.end() > start && from.test(each)) {
                start = each.end();
            }
        }
        return text.substring(start, said.start());
    }

    /** 근거로 댄 칸에 이 단위의 수가 있다. */
    private boolean isCited(Unit unit) {
        return known.stream()
                .anyMatch(each -> each.measure.unit() == unit && cited.contains(each.field.name()));
    }

    /** 더해도 되는 수. 재고와 구성, 상품값과 비용이다. 사용 시간이나 무게는 이미 더해서 적었을 수 있어, 더 준다고 적은 것만 더한다. */
    private boolean isAddable(Measure said, Unit unit) {
        return unit.counts
                || unit == Unit.PERCENT
                || known.stream()
                        .anyMatch(each ->
                                each.measure.unit() == unit && MORE.matcher(each.after).find())
                || unit == Unit.WON
                        && product != null
                        && (said.written().compareTo(BigDecimal.valueOf(product.price())) == 0
                                || known.stream()
                                        .anyMatch(each ->
                                                "deliveryCost".equals(each.field.key())
                                                        && each.measure
                                                                        .value()
                                                                        .compareTo(said.value())
                                                                == 0));
    }

    /**
     * 같은 글에서 말한 수들을 더하거나 뺀 값. "안에 둘, 밖에 넷 해서 모두 여섯 개", "8시간에 케이스까지 32시간이라 24시간 더"
     *
     * <p>더하거나 뺀 수들은 저마다 따로 견주므로, 상품 정보와 다른 수로 계산하면 그 수가 막힌다.
     */
    private boolean isMadeOfSaid(Measure said, String after) {
        List<Measure> before =
                read.stream()
                        .filter(each ->
                                each.end() <= said.start()
                                        && (each.unit() == said.unit() || each.unit() == null)
                                        && !(facts.sellsShoeSizes() && isShoeSize(each)))
                        .toList();
        if (before.size() < 2 || said.unit() == null) {
            return false;
        }
        String between = text.substring(before.getFirst().end(), said.start());
        if (SUMMED.matcher(between).find()
                && before.stream()
                        .allMatch(
                                each -> isAddable(each, said.unit()) && isKnown(each, said.unit()))
                && before.stream()
                                .map(Measure::written)
                                .reduce(BigDecimal.ZERO, BigDecimal::add)
                                .compareTo(said.written())
                        == 0) {
            return true;
        }
        if (!APART.matcher(after).find()
                && !(said.unit() == Unit.WON && MINUS.matcher(between).find())) {
            return false;
        }
        // "118, 124, 130이라 6센티씩 커져요"는 나란히 말한 두 수의 차이다.
        boolean each = EACH.matcher(after).lookingAt();
        return before.stream()
                .anyMatch(one ->
                        before.stream()
                                .filter(other ->
                                        !each
                                                || Math.abs(
                                                                before.indexOf(one)
                                                                        - before.indexOf(other))
                                                        == 1)
                                .anyMatch(other ->
                                        one.written()
                                                                .subtract(other.written())
                                                                .compareTo(said.written())
                                                        == 0
                                                && isKnown(one, said.unit())
                                                && isKnown(other, said.unit())));
    }

    /** "카드 할인까지 받으시면 113,000원". 상품 정보에도 카드로 얼마를 빼 준다고 적혀 있어야 한다. */
    private boolean isPriceByCard(Measure said, String clause) {
        Matcher by = BY_CARD.matcher(clause);
        return said.unit() == Unit.WON
                && product != null
                && by.find()
                && known.stream()
                        .filter(each -> each.discount && each.measure.unit() == Unit.WON)
                        .filter(each ->
                                each.field
                                        .text()
                                        .substring(
                                                Math.max(0, each.measure.start() - NEAR),
                                                each.measure.start())
                                        .contains(by.group()))
                        .anyMatch(each ->
                                BigDecimal.valueOf(product.price())
                                                .subtract(each.measure.value())
                                                .compareTo(said.value())
                                        == 0);
    }

    /** "한 짝이 245g이니까 한 켤레면 490g". 상품 정보에는 둘 가운데 하나만 적는다. */
    private boolean isPairOf(Measure said) {
        String before = textBefore(said, each -> false);
        return HALF.matcher(before).find()
                && PAIRED.matcher(before).find()
                && saidBefore(said)
                        .filter(each -> each.unit() == said.unit() && isWritten(each))
                        .map(Measure::value)
                        .anyMatch(each ->
                                each.add(each).compareTo(said.value()) == 0
                                        || said.value().add(said.value()).compareTo(each) == 0);
    }

    /** "가슴둘레 114cm니까 단면은 57cm", "폭은 27cm이고 지퍼를 열면 5cm 늘어나 32cm" */
    private boolean isHalfOrWidened(Measure said) {
        if (said.unit() == null || said.unit().counts || said.unit() == Unit.WON) {
            return false;
        }
        String before = textBefore(said, each -> false);
        boolean flat = before.contains("단면");
        // 늘렸다는 말이 없으면 평소의 크기로 들린다.
        boolean widened = WIDENED.matcher(before).find();
        List<Known> same =
                known.stream().filter(each -> each.measure.unit() == said.unit()).toList();
        return same.stream()
                .anyMatch(each ->
                        flat && said.value().add(said.value()).compareTo(each.measure.value()) == 0
                                || widened
                                        && each.after.matches(
                                                "\\s*(?:가|이)?\\s*(?:더\\s*)?(?:늘어|커지).*")
                                        && same.stream()
                                                .anyMatch(other ->
                                                        other.measure
                                                                        .value()
                                                                        .add(each.measure.value())
                                                                        .compareTo(said.value())
                                                                == 0));
    }

    private Stream<Measure> saidBefore(Measure said) {
        return read.stream().filter(each -> each.end() <= said.start());
    }

    private boolean isWritten(Measure said) {
        return known.stream()
                .anyMatch(each -> each.measure.unit() == said.unit() && each.measure.sameAs(said));
    }

    /** "XL이 L보다 총장은 2cm 더 길어요" */
    private boolean isDifferenceOfSizes(Measure said, String after) {
        if (sizesSaid.size() != 2 || !APART.matcher(after).find()) {
            return false;
        }
        List<Known> same =
                known.stream().filter(each -> each.measure.unit() == said.unit()).toList();
        List<Known> next = named(same, said);
        String before = textBefore(said, each -> false);
        int nearest = same.stream().mapToInt(each -> lastName(before, each)).max().orElse(-1);
        // "L 총장이 111cm, XL은 거기서 3cm 더 길어요"의 총장
        List<Measure> named =
                (next.isEmpty() && nearest >= 0
                                ? same.stream()
                                        .filter(each -> lastName(before, each) == nearest)
                                        .toList()
                                : next)
                        .stream().map(Known::measure).toList();
        return named.size() == 2
                && named.getFirst()
                                .value()
                                .subtract(named.getLast().value())
                                .abs()
                                .compareTo(said.value())
                        == 0;
    }

    /** "두 벌 담으시면 4천 원 빼서 십만 원". 빼는 돈은 상품 정보에 적혀 있어야 한다. */
    private boolean isPriceOfMany(Measure said) {
        if (said.unit() != Unit.WON || sums == null) {
            return false;
        }
        String sentence = textBefore(said, each -> false);
        List<Measure> before =
                saidBefore(said)
                        .filter(each -> each.start() >= said.start() - sentence.length())
                        .toList();
        List<BigDecimal> less = new ArrayList<>(List.of(BigDecimal.ZERO));
        before.stream()
                .filter(each ->
                        each.unit() == Unit.WON && isDiscount(text, each) && isWritten(each))
                .forEach(each -> less.add(each.value()));
        // 빼 준다고 말했으면 빼고 난 값이어야 한다.
        BigDecimal off = less.getLast();
        return before.stream()
                .filter(each ->
                        each.unit() != null
                                && each.unit().counts
                                && each.written().compareTo(BigDecimal.ONE) > 0)
                .map(each -> sums.of(Unit.WON, each))
                .filter(Objects::nonNull)
                .anyMatch(each -> each.subtract(off).compareTo(said.value()) == 0);
    }

    /** "한 봉지에 12g, 스무 봉이면 240g". 하나의 값과 개수가 모두 상품 정보에 있어야 한다. */
    private boolean isProductOfSaid(Measure said) {
        if (said.unit() == null || said.unit() == Unit.WON || said.unit() == Unit.LENGTH) {
            return false;
        }
        List<Measure> before = saidBefore(said).toList();
        for (int i = 0; i + 1 < before.size(); i++) {
            Measure one = before.get(i);
            Measure many = before.get(i + 1);
            if (one.unit() == said.unit()
                    && many.unit() != null
                    && many.unit().counts
                    && FOR_ONE.matcher(text.substring(0, one.start())).find()
                    && isWritten(one)
                    && isWritten(many)
                    && one.value().multiply(many.value()).compareTo(said.value()) == 0) {
                return true;
            }
        }
        return false;
    }

    /** "네 봉지를 사면 한 봉지를 더 드려요"의 다섯 봉지 */
    private boolean isWithBonus(Measure said) {
        if (said.unit() == null || !said.unit().counts) {
            return false;
        }
        for (int i = 0; i + 1 < known.size(); i++) {
            Known bought = known.get(i);
            Known more = known.get(i + 1);
            if (bought.field == more.field
                    && bought.measure.unit() == said.unit()
                    && more.measure.unit() == said.unit()
                    && MORE.matcher(more.after).find()
                    && bought.measure.value().add(more.measure.value()).compareTo(said.value())
                            == 0) {
                return true;
            }
        }
        return false;
    }

    /** "20봉에 18,900원이니까 한 잔에 천 원이 안 돼요" */
    private boolean isPriceOfOne(Measure said, String after) {
        Matcher one = FOR_ONE.matcher(text.substring(0, said.start()));
        if (said.unit() != Unit.WON || sums == null || !one.find()) {
            return false;
        }
        // "개당"은 "1개당"이다.
        Unit unit =
                Measure.read(one.group().replaceFirst("^(?=[개장알])", "1")).stream()
                        .map(Measure::unit)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(null);
        BigDecimal price = sums.priceOfOne(unit);
        return price != null && fitsSum(price, said, after);
    }

    /** 더하거나 뺀 수도 상품 정보나 재고에 있는 것이어야 한다. */
    private boolean isKnown(Measure said, Unit unit) {
        Measure read = said.unit() == null ? Measure.of(unit, said) : said;
        String clause = clauseAround(said);
        return known.stream()
                        .anyMatch(each -> each.measure.unit() == unit && each.measure.sameAs(read))
                || fitsAnySum(read)
                || isStockOfOption(said, clause) && left(said, "", clause) == null;
    }

    private boolean fitsAnySum(Measure said) {
        BigDecimal sum = sums == null ? null : sums.of(said.unit(), countBefore(said));
        return sum != null && sum.compareTo(said.value()) == 0;
    }

    /** "배송비까지 더하면 208,000원", "설치까지 부르시면 배송비 포함해서 35,000원" */
    private Blocked withDelivery(Measure said, String after) {
        stated = true;
        String before = textBefore(said, each -> false);
        boolean installing = before.contains("설치");
        boolean delivering = before.contains("배송");
        List<BigDecimal> extras =
                !installing
                        ? deliveryCosts(before)
                        : !delivering
                                ? costs("설치")
                                : deliveryCosts(before).stream()
                                        .flatMap(one -> costs("설치").stream().map(one::add))
                                        .toList();
        if (extras.isEmpty()) {
            // 배송비를 적지 않은 상품이다. 무료인지 알 수 없다.
            return new Blocked(Reason.UNSUPPORTED, null);
        }
        BigDecimal price = BigDecimal.valueOf(product.price());
        Range range = Range.read(after);
        // 배송비가 여럿이어도, 그 가운데 하나를 더한 값을 그대로 말하고 미만이라고 하면 틀리다.
        boolean onLine =
                range != null
                        && !range.even()
                        && extras.stream()
                                .anyMatch(extra -> price.add(extra).compareTo(said.value()) == 0);
        boolean fits =
                !onLine
                        && extras.stream()
                                .anyMatch(extra ->
                                        fitsSum(price.add(extra), said, after)
                                                || installing
                                                        && delivering
                                                        && fitsSum(extra, said, after));
        return fits
                ? null
                : new Blocked(
                        Reason.MISMATCH,
                        known.stream()
                                .map(Known::field)
                                .filter(field -> "deliveryCost".equals(field.key()))
                                .findFirst()
                                .map(Field::name)
                                .orElse(facts.nameOf("price")));
    }

    /** 제주처럼 따로 적은 곳은 그곳을 말했을 때만 본다. */
    private List<BigDecimal> deliveryCosts(String before) {
        List<BigDecimal> usual = costs("");
        if (!FAR_AWAY.matcher(before).find()) {
            return usual;
        }
        // "3,000원, 제주 5,000원 추가"는 8,000원이다.
        List<BigDecimal> far = costs("제주");
        return Stream.concat(
                        far.stream(), far.stream().flatMap(one -> usual.stream().map(one::add)))
                .toList();
    }

    /**
     * @param of "설치", "제주". 비어 있으면 어느 것도 아닌 보통 배송비다
     */
    private List<BigDecimal> costs(String of) {
        List<BigDecimal> costs = new ArrayList<>();
        boolean mentioned = false;
        boolean written = false;
        for (Known each : known) {
            boolean delivery = "deliveryCost".equals(each.field.key());
            String label = labelOf(each);
            if (each.measure.unit() == Unit.WON
                    && (delivery || label.contains("배송비"))
                    && kindOf(label).equals(of)) {
                mentioned = true;
                // "4만 원 이상 무료"의 4만 원과 "반품 5,000원"은 배송비를 적은 것이 아니다.
                if (Range.read(each.after) == null && !RETURNED.matcher(label).find()) {
                    written = true;
                    if (!FREE_ORDER.matcher(each.after).lookingAt()) {
                        costs.add(each.measure.value());
                    }
                }
            }
        }
        boolean priced = written;
        // 배송비를 어디든 적었으면, 설명의 "4만 원 이상 무료 배송, 부산 한정"처럼 떼어 적은 조건을 놓칠 수 있어 배송비 칸만 본다.
        boolean everywhere = of.isEmpty() && !mentioned;
        if (fields.stream()
                .filter(field -> everywhere || "deliveryCost".equals(field.key()))
                .anyMatch(field -> isFreeDelivery(field, of, priced))) {
            costs.add(BigDecimal.ZERO);
        }
        return costs;
    }

    /**
     * 무료라고 적혔고, 이 상품 하나로 그 조건을 채운다.
     *
     * @param priced 배송비를 따로 적었는가. 그러면 "부산은 무료 배송"처럼 우리가 모르는 조건일 수 있어, 금액이나 개수 조건만 적혔고 그것을 채울 때만 무료로
     *     본다
     */
    private boolean isFreeDelivery(Field field, String of, boolean priced) {
        for (String part : FREE_END.split(field.text())) {
            String rest = part;
            boolean known = !priced;
            boolean met = part.contains("배송") || "deliveryCost".equals(field.key());
            for (Measure each : Measure.read(part).reversed()) {
                Matcher from = FREE_FROM.matcher(part.substring(each.end()));
                if (from.lookingAt()) {
                    known = true;
                    int real = each.unit() == Unit.WON ? product.price() : 1;
                    int left = BigDecimal.valueOf(real).compareTo(each.value());
                    met &=
                            (each.unit() == Unit.WON || each.unit() != null && each.unit().counts)
                                    && (from.group("over") == null ? left >= 0 : left > 0);
                    rest =
                            rest.substring(0, each.start())
                                    // "만 5만 원 이상"의 앞 "만"은 이미 지운 자리까지 읽는다.
                                    + rest.substring(
                                            Math.min(each.end() + from.end(), rest.length()));
                }
            }
            if (known
                    && met
                    && (priced
                            ? NO_OTHER_CONDITION.matcher(rest).matches()
                            : !NOT_FREE.matcher(rest).find())
                    // 조건을 지우면 "제주 제외 3만 원 이상 무료 배송"이 제주의 무료로 읽혀, 지우기 전의 글도 본다.
                    && isFreeFor(of, rest)
                    && isFreeFor(of, part)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFreeFor(String of, String text) {
        return Stream.of(COST_END.split(text))
                .anyMatch(one -> one.contains("무료") && kindOf(one).equals(of));
    }

    private static String kindOf(String label) {
        return FAR_AWAY.matcher(label).find() ? "제주" : label.contains("설치") ? "설치" : "";
    }

    /** 이 값의 앞에 적은 말. "배송 3,000원, 설치 20,000원"의 20,000원이면 "설치"다. */
    private static String labelOf(Known cost) {
        String[] parts = COST_END.split(cost.before + "^");
        return parts[parts.length - 1];
    }

    /** "두 세트 사시면 29,800원"의 두 세트. */
    private Measure countBefore(Measure said) {
        Measure before = null;
        for (Measure each : read) {
            if (each.end() <= said.start() && each.unit() != null) {
                before = each;
            }
        }
        return before != null
                        && (before.unit().counts
                                || before.unit() == Unit.WEIGHT
                                || before.unit() == Unit.VOLUME)
                        && UP_TO_SUM.matcher(text.substring(before.end(), said.start())).matches()
                ? before
                : null;
    }

    private boolean fitsSum(BigDecimal sum, Measure said, String after) {
        Range range = Range.read(after);
        if (range != null && !range.even()) {
            return range.holds(sum, said.value());
        }
        BigDecimal apart = sum.subtract(said.value()).abs();
        if (ROUGHLY.matcher(after).lookingAt()
                || ABOUT_BEFORE.matcher(text.substring(0, said.start())).find()) {
            return apart.compareTo(sum.multiply(new BigDecimal("0.02"))) <= 0;
        }
        boolean rounded = said.unit() == Unit.WON || said.unit() == Unit.PERCENT;
        return rounded && apart.compareTo(BigDecimal.ONE) < 0
                || fits(new Measure(said.unit(), sum, sum, "", 0, 0), said, after);
    }

    /** "두 세트에 14,900원"과 "전부 12알"은 적힌 수이지만 그 값이 아니다. */
    private Blocked wrongSum(Measure said, String after, BigDecimal sum) {
        if (said.unit() == Unit.WON) {
            boolean isPriceOfOne = said.value().compareTo(BigDecimal.valueOf(product.price())) == 0;
            // "한 팩에 3천 원꼴"은 한 팩의 값이라고 말한 것이라, 배송비와 같아도 틀리다.
            boolean claimed =
                    countBefore(said) != null
                            && ROUGHLY.matcher(after).lookingAt()
                            && !REGULAR_TALK.matcher(clauseAround(said)).find();
            return sum != null && (isPriceOfOne || claimed)
                    ? new Blocked(Reason.MISMATCH, facts.nameOf("price"))
                    : null;
        }
        Measure count = countBefore(said);
        if (sum != null
                && count != null
                && count.written().compareTo(BigDecimal.ONE) > 0
                && PER_UNIT.matcher(text.substring(count.end())).lookingAt()
                && !EACH.matcher(after).lookingAt()
                && !fitsSum(sum, said, after)) {
            // "두 봉지에 420g"의 420g은 한 봉지의 것이다.
            return known.stream()
                    .filter(each -> each.measure.sameAs(said))
                    .findFirst()
                    .map(each -> new Blocked(Reason.MISMATCH, each.field.name()))
                    .orElse(null);
        }
        BigDecimal all = sums.of(said.unit(), null);
        if (all == null
                || EACH.matcher(after).lookingAt()
                || !IN_TOTAL.matcher(textBefore(said, each -> each.unit() != null)).find()
                || fitsSum(all, said, after)) {
            return null;
        }
        return fields.stream()
                .filter(field -> field.key() != null && CONTENTS.contains(field.key()))
                .findFirst()
                .map(field -> new Blocked(Reason.MISMATCH, field.name()))
                .orElse(null);
    }

    private boolean isRegularPrice(Measure said) {
        BigDecimal regular = regularPrice();
        return regular != null && regular.compareTo(said.value()) == 0;
    }

    private boolean isSameName(Measure known, Measure said) {
        return known.isNamedLike(said)
                || words.groups().stream()
                        .flatMap(group -> group.words().stream())
                        .anyMatch(word ->
                                word.is().matcher(known.of()).find()
                                        && word.is().matcher(said.of()).find());
    }

    /** "색은 세 가지예요" */
    private boolean isCountOfOptions(Measure said, String after) {
        return said.unit() == Unit.KIND
                && product != null
                && Stream.<Function<ProductOption, String>>of(
                                ProductOption::color, ProductOption::size)
                        .map(name -> product.options().stream().map(name).distinct().count())
                        .anyMatch(count -> fitsCount(count, said, after));
    }

    private boolean fitsCount(long count, Measure said, String after) {
        BigDecimal real = BigDecimal.valueOf(count);
        return fits(new Measure(said.unit(), real, real, "", 0, 0), said, after);
    }

    private boolean anyFits(List<Known> known, Measure said, String after) {
        return known.stream()
                .anyMatch(each ->
                        LIMIT.matcher(each.after).lookingAt()
                                ? each.measure.sameAs(said)
                                : fits(each.measure, said, after));
    }

    /** "4만 원대", "5만 원이 안 돼요", "700g쯤"은 그 값이 아니라 범위다. */
    private boolean fits(Measure known, Measure said, String after) {
        if (known.unit() != said.unit()) {
            return known.sameAs(said);
        }
        BigDecimal real = known.value();
        BigDecimal value = said.value();
        if (BAND.matcher(after).lookingAt()) {
            BigDecimal step = BigDecimal.ONE.movePointLeft(value.stripTrailingZeros().scale());
            return real.compareTo(value) >= 0 && real.compareTo(value.add(step)) < 0;
        }
        Range range = Range.read(after);
        if (range != null) {
            return range.holds(real, value);
        }
        if (ABOUT.matcher(after).lookingAt()
                || ABOUT_BEFORE.matcher(text.substring(0, said.start())).find()) {
            return real.subtract(value).abs().compareTo(real.abs().multiply(new BigDecimal("0.1")))
                    <= 0;
        }
        return real.compareTo(value) == 0;
    }

    /** 세는 말이 붙었거나 "여섯, "처럼 혼자 쓴 수 */
    private static boolean isCounted(Measure each) {
        return each.unit() != null
                ? each.unit().counts
                : each.end() - each.start() <= 2 && each.written().compareTo(BigDecimal.TEN) <= 0;
    }

    /** "카키 280은 두 켤레, 그레이 280은 다섯 켤레 있어요" */
    private boolean isStockOfOption(Measure said, String clause) {
        if (product == null
                || !(said.unit() == null ? isCounted(said) : Sums.WHOLE.contains(said.unit()))) {
            return false;
        }
        String before = textBefore(said, NumberCheck::isCounted);
        if (STILL.matcher(before).find() && THERE_IS.matcher(clause).find()
                || SUMMED.matcher(before).find() && isSumOfOptions(said, clause)) {
            return true;
        }
        before = before.substring(Math.max(0, before.length() - clause.length()));
        String rest = LETTER_SIZE.matcher(before).replaceAll(" ");
        if (facts.sellsShoeSizes()) {
            rest = rest.replaceAll("[0-9]{3}", " ");
        }
        for (ProductOption option : product.options()) {
            if (option.color() != null) {
                rest = rest.replace(option.color().toLowerCase(Locale.ROOT), " ");
            }
        }
        for (Word color : words.colors()) {
            rest = color.say().matcher(rest).replaceAll(" ");
        }
        return !rest.equals(before) && STOCK_FILLER.matcher(rest).replaceAll("").isBlank();
    }

    /** "그레이는 여섯, 브라운은 여덟 해서 열네 켤레" */
    private boolean isSumOfOptions(Measure said, String clause) {
        List<Measure> before =
                read.stream()
                        .filter(each -> each.end() <= said.start() && isCounted(each))
                        .toList();
        return before.size() > 1
                && before.stream()
                        .allMatch(each ->
                                clause.equals(clauseAround(each)) && isStockOfOption(each, clause));
    }

    /** "세 벌 남았어요" */
    private Blocked left(Measure said, String after, String clause) {
        stated = true;
        if (product == null) {
            return new Blocked(Reason.UNSUPPORTED, null);
        }
        // 여러 조합을 늘어놓으면 바로 앞에 말한 것의 수다.
        String near = textBefore(said, NumberCheck::isCounted);
        String whole =
                clause.contains(near.strip()) && !SUMMED.matcher(near).find() ? near : clause;
        List<ProductOption> scope = facts.scope(whole);
        if (scope.size() == product.options().size()) {
            scope = facts.scope(clause);
        }
        boolean fits =
                EACH.matcher(near + after).find()
                        ? scope.stream().allMatch(each -> isStock(List.of(each), said, after))
                        : isStock(scope, said, after)
                                || isStock(facts.scope(whole, facts.colorsIn(clause)), said, after);
        return fits ? null : new Blocked(Reason.MISMATCH, facts.nameOf("stock"));
    }

    private boolean isStock(List<ProductOption> options, Measure said, String after) {
        return fitsCount(options.stream().mapToLong(ProductOption::stock).sum(), said, after);
    }
}
