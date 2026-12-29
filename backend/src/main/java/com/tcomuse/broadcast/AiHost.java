package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Story;
import com.tcomuse.broadcast.HostLine.Emotion;
import com.tcomuse.broadcast.HostLine.Gesture;
import com.tcomuse.broadcast.HostLine.ReplyTo;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 방송 하나에서 AI 진행자가 다음에 할 말을 고른다. 손님의 질문, 조용할 때 말 걸기, 대본의 순서로 본다.
 *
 * <p>임시(#315, #316): 모델을 부르지 않고 승인한 대본의 예시를 그대로 말한다. 문장을 앞뒤 상황에 맞게 새로 만드는 일이 여기에 들어온다. 무엇을 말했는지는
 * 메모리에만 있어 서버를 다시 켜면 처음부터 센다.
 */
class AiHost {

    /** 임시. 이보다 오래 기다린 질문은 이미 지나간 이야기라 답하지 않는다. */
    private static final Duration STALE = Duration.ofSeconds(90);

    /** 임시. 이만큼 채팅이 없으면 말을 건다. */
    private static final Duration QUIET = Duration.ofSeconds(45);

    /** 임시. 같은 말은 이만큼 지난 뒤에만 다시 한다. 손님에게 답하는 말은 빼고. */
    private static final Duration AGAIN = Duration.ofMinutes(10);

    /** 임시. 잡담에 답하는 같은 말은 이만큼 지난 뒤에만 다시 한다. */
    private static final Duration AGAIN_IN_CHAT = Duration.ofMinutes(2);

    /** 임시. 채팅이 몰려도 상품 소개가 멈추지 않게, 잇달아 이만큼 답하면 대본을 한마디 한다. */
    private static final int ANSWERS_IN_A_ROW = 2;

    /** 임시. 밀린 글이 없으면 이만큼까지 주고받는다. */
    private static final int CALM_ANSWERS_IN_A_ROW = 4;

    /** 임시. 진행자가 대본 없이 하는 짧은 말. 오래전에 말한 것부터 말한다. */
    static final List<String> UNKNOWN =
            List.of(
                    "그건 저도 잘 모르겠어요. 아는 척은 안 할게요.",
                    "그건 제가 답을 못 드려요. 짐작으로 말하지는 않을게요.",
                    "그건 제가 모르는 이야기예요. 옷에 대해 궁금한 건 더 물어봐 주세요.");

    static final List<String> WELCOME =
            List.of(
                    "어서 오세요, 반가워요. 편하게 보시다가 궁금한 건 채팅으로 물어봐 주세요.",
                    "안녕하세요, 와 주셔서 고마워요. 오늘은 겉옷 이야기 하고 있어요.");

    private static final List<String> SMALL_TALK =
            List.of(
                    "네, 채팅 잘 보고 있어요. 하고 싶은 말 편하게 써 주세요.",
                    "말 걸어 주셔서 고마워요. 보다가 궁금한 건 바로 물어봐 주세요.",
                    "읽었어요. 이렇게 한마디씩 남겨 주시면 저도 신이 나요.",
                    "오, 그렇군요. 그 이야기 조금만 더 들려주세요.");

    private static final Pattern NO_SOUND =
            Pattern.compile("(소리|음성|목소리).{0,6}(안|없|꺼)|안 ?들려|안 ?들립|음소거|무음");

    /** 옷이 아니라 이 방송을 묻는 말. 대본에는 없으니 여기서 답한다. */
    private static final Map<Pattern, List<String>> ABOUT_SHOW = new LinkedHashMap<>();

    private static final Map<Pattern, List<String>> CHATTER = new LinkedHashMap<>();

    static {
        ABOUT_SHOW.put(
                NO_SOUND,
                List.of(
                        "소리가 안 들리시면 화면 오른쪽 위에 있는 소리 켜기를 눌러 주세요.",
                        "소리가 아직 안 나오면 이 탭과 컴퓨터 소리도 한번 봐 주세요."));
        ABOUT_SHOW.put(
                Pattern.compile(
                        "사고 ?싶|(어떻게|어디서|어디에서|어케) ?(사|구매|주문|결제)|사려면|(구매|주문|결제) ?(하려|방법|버튼|는 ?어|은 ?어|어떻|어디)"),
                List.of("지금 보시는 옷은 화면에 있는 구매 버튼을 누르면 주문할 수 있어요."));
        ABOUT_SHOW.put(
                Pattern.compile("^(?!.*(이거|저거|상품|제품|패딩|옷|브랜드)).*이름|자기 ?소개|누구(세요|예요|에요|야|니|신)"),
                List.of("제 이름은 솔이예요. 이 방송을 맡은 AI 진행자예요."));
        ABOUT_SHOW.put(
                Pattern.compile("노래.{0,6}(해|불러|부를|하자|할)"),
                List.of("노래는 아직 못 해요. 대신 패딩 이야기는 밤새 할 수 있어요."));
        CHATTER.put(Pattern.compile("안녕|하이|반가|ㅎㅇ|왔어요|왔습니다"), WELCOME);
        CHATTER.put(
                Pattern.compile("살게|샀어|샀습|샀다|주문했|구매했|결제했|질렀"),
                List.of("고마워요. 받아 보시고 마음에 드셨으면 좋겠어요.", "와, 고마워요. 따뜻하게 잘 입어 주세요."));
        CHATTER.put(
                Pattern.compile("별로|노잼|재미없|못생|구려|실망|싫|(맘|마음)에 ?안"),
                List.of("그렇게 보실 수도 있죠. 어떤 점이 걸리는지 알려 주시면 그 이야기부터 할게요."));
        CHATTER.put(
                Pattern.compile("ㅋㅋ|ㅎㅎ|웃기|웃겨|재밌|재미있"),
                List.of(
                        "웃어 주셔서 고마워요. 저 방금 조금 뿌듯했어요.",
                        "같이 웃어 주시니까 방송할 맛이 나네요.",
                        "웃으셨죠? 그럼 저 오늘 할 일 절반은 했어요."));
        CHATTER.put(
                Pattern.compile("예쁘|예뻐|이쁘|이뻐|귀엽|귀여|멋지|멋있|최고|좋다|좋네|좋아요|맘에|마음에"),
                List.of("좋게 봐 주셔서 고마워요. 어떤 점이 마음에 드셨는지도 들려주세요.", "그렇게 말해 주시니까 힘이 나요. 고마워요."));
        CHATTER.put(
                Pattern.compile("잘 ?가|바이|갈게|나갈게|수고"),
                List.of("와 주셔서 고마워요. 조심히 들어가세요.", "같이 있어 주셔서 고마웠어요. 또 오세요."));
    }

    private static final String FIXED = "가격은 제가 못 바꿔요. %s, 지금 %,d원이에요.";
    private static final String OTHER = "%s 이야기예요. ";
    private static final String WRITTEN = "상품 설명에는 이렇게 적혀 있어요. %s.";

    private static final Pattern STOCK = Pattern.compile("재고|남았|남아|품절|매진");

    private static final Pattern SHOW_ME =
            Pattern.compile("보여 ?(줘|주|달|봐)|보고 ?싶|소개.{0,3}(해|부탁)|넘어가 ?(줘|주|자)");

    private static final Pattern NEXT_ONE = Pattern.compile("(다음|다른) ?(거|것|건|상품|제품|옷|패딩)");

    private static final Pattern BARGAIN =
            Pattern.compile("깎아|반값|에누리|(할인|싸게|가격|값).{0,8}(해 ?줘|해 ?주|바꿔|내려|낮춰)");

    /** 상품이 없는 이야기 가운데 정한 때에만 하는 것. */
    private static final Pattern CLOSING = Pattern.compile("끝인사|끝낼|마칠|마무리 인사");

    private static final Pattern SILENCE = Pattern.compile("조용|채팅이 없|말이 없");
    private static final Pattern MOVING = Pattern.compile("넘어갈|상품을 바꿀");
    private static final Pattern ONLY_WHEN_TRUE = Pattern.compile("안 남|수량이 적|남은 수량|여럿");

    record Chat(long id, String nickname, String body) {}

    /** 할 말. {@code introduce}가 있으면 말하기 전에 그 상품으로 넘긴다. */
    record Say(
            String text,
            Emotion emotion,
            Gesture gesture,
            Long productId,
            ReplyTo replyTo,
            Long introduce) {}

    private record Asked(Chat chat, Instant at) {}

    private final List<Story> stories;
    private final List<Long> order;
    private final Map<Long, String> descriptions;
    private final Map<String, Instant> saidAt = new HashMap<>();

    /** 지금 상품을 보이는 동안 말한 이야기. 상품을 넘기면 비운다. */
    private final Set<String> told = new HashSet<>();

    private final Deque<Asked> waiting = new ArrayDeque<>();

    private boolean greeted;
    private int answered;
    private int position = -1;
    private Instant lastHeard;
    private Chat chatter;

    /** 지금. {@link #hear}와 {@link #next}가 불릴 때 맞춘다. */
    private Instant now;

    /**
     * @param descriptions 상품 번호와 상품 설명
     * @param greeted 이미 진행하던 방송을 서버가 다시 켜져 이어받으면 인사를 되풀이하지 않는다
     */
    AiHost(AiScript script, Map<Long, String> descriptions, boolean greeted, Instant now) {
        this.descriptions = descriptions;
        this.stories = script.stories().stream().filter(story -> !story.removed()).toList();
        this.order =
                stories.stream().map(Story::productId).filter(Objects::nonNull).distinct().toList();
        this.greeted = greeted;
        this.lastHeard = now;
        this.now = now;
    }

    /** 새 글을 듣는다. 곧 답할 글이 있으면 그 가운데 마지막 것을 준다. */
    Optional<Chat> hear(List<Chat> chats, Instant now) {
        this.now = now;
        Chat noticed = null;
        for (Chat chat : chats) {
            lastHeard = now;
            if (isQuestion(chat.body())) {
                noticed = waiting.size() < ANSWERS_IN_A_ROW ? chat : noticed;
                waiting.add(new Asked(chat, now));
            } else if (reply(chat).isPresent()) {
                // 잡담은 쌓아 두지 않는다. 마지막 것에만 답한다.
                noticed = waiting.isEmpty() ? chat : noticed;
                chatter = chat;
            }
        }
        return Optional.ofNullable(noticed);
    }

    private static boolean isQuestion(String text) {
        return AiAnswerFinder.isQuestion(text)
                || aboutShow(text).isPresent()
                || SHOW_ME.matcher(text).find()
                || BARGAIN.matcher(text).find()
                || STOCK.matcher(text).find();
    }

    /** 이 방송을 묻는 말에 할 답. "사고 싶은데 얼마예요?"처럼 옷도 함께 물으면 옷 이야기로 답한다. */
    private static Optional<List<String>> aboutShow(String text) {
        return ABOUT_SHOW.entrySet().stream()
                .filter(about -> about.getKey().matcher(text).find())
                .findFirst()
                .filter(about ->
                        about.getKey() == NO_SOUND || !AiAnswerFinder.asksAboutProduct(text))
                .map(Map.Entry::getValue);
    }

    /** 다음 한마디. 대본에 할 말이 하나도 없으면 비어 있다. */
    Optional<Say> next(List<BroadcastProduct> products, Predicate<String> voiced, Instant now) {
        this.now = now;
        if (!greeted) {
            greeted = true;
            Optional<Story> hello = stories.stream().filter(AiHost::saysAi).findFirst();
            if (hello.isPresent()) {
                return Optional.of(
                        tell(hello.get(), products, voiced, Emotion.HAPPY, Gesture.GREET));
            }
        }
        while (!waiting.isEmpty() && canAnswerMore()) {
            Asked asked = waiting.poll();
            if (asked.at().plus(STALE).isAfter(now)) {
                Optional<Say> answer = answer(asked.chat(), products, voiced);
                if (answer.isPresent()) {
                    answered++;
                    return answer;
                }
            }
        }
        if (chatter != null && canAnswerMore()) {
            Chat chat = chatter;
            chatter = null;
            Optional<String> reply = reply(chat);
            if (reply.isPresent()) {
                answered++;
                return Optional.of(smallTalk(chat, reply.get()));
            }
        }
        answered = 0;
        if (lastHeard.plus(QUIET).isBefore(now)) {
            lastHeard = now;
            Optional<Story> silence = situation(SILENCE).filter(this::isLeft);
            if (silence.isPresent()) {
                return Optional.of(
                        tell(silence.get(), products, voiced, Emotion.HAPPY, Gesture.THINK));
            }
        }
        return goOn(products, voiced);
    }

    private boolean canAnswerMore() {
        return answered < (waiting.size() > 1 ? ANSWERS_IN_A_ROW : CALM_ANSWERS_IN_A_ROW);
    }

    /** 방송을 끝낼 때의 인사. */
    Optional<Say> goodbye(List<BroadcastProduct> products, Predicate<String> voiced) {
        return situation(CLOSING)
                .map(story -> tell(story, products, voiced, Emotion.HAPPY, Gesture.BOW));
    }

    private Optional<Say> answer(
            Chat chat, List<BroadcastProduct> products, Predicate<String> voiced) {
        String text = chat.body();
        ReplyTo to = new ReplyTo(chat.nickname(), text);
        Long mentioned = mentioned(text, products);
        boolean bargain = BARGAIN.matcher(text).find();
        if (bargain || STOCK.matcher(text).find()) {
            Long about = mentioned != null ? mentioned : currentId();
            return products.stream()
                    .filter(product -> about != null && product.id() == about)
                    .findFirst()
                    .map(product ->
                            new Say(
                                    bargain
                                            ? FIXED.formatted(product.name(), product.price())
                                            : stock(product),
                                    Emotion.RELAXED,
                                    Gesture.SHOW,
                                    product.id(),
                                    to,
                                    null));
        }
        Optional<Say> aboutShow =
                aboutShow(text)
                        .map(texts ->
                                new Say(
                                        longestAgo(texts, voiced),
                                        Emotion.HAPPY,
                                        Gesture.NOD,
                                        null,
                                        to,
                                        null));
        if (aboutShow.isPresent()) {
            return aboutShow;
        }
        Long wanted = mentioned == null && NEXT_ONE.matcher(text).find() ? nextId() : mentioned;
        if (wanted != null
                && SHOW_ME.matcher(text).find()
                && !AiAnswerFinder.asksAboutProduct(text)
                && left(wanted, products, voiced).isPresent()) {
            return Optional.of(show(wanted, to, products, voiced));
        }
        String asked = withoutNames(text, products);
        return Optional.of(
                fromDescription(asked, mentioned, to, stories)
                        .or(() -> fromScript(asked, mentioned, to, products, voiced))
                        .or(() ->
                                fromDescription(
                                        asked,
                                        mentioned,
                                        to,
                                        stories.stream()
                                                .filter(s ->
                                                        Objects.equals(s.productId(), mentioned))
                                                .toList()))
                        .orElseGet(() ->
                                new Say(
                                        longestAgo(UNKNOWN, voiced),
                                        Emotion.SAD,
                                        Gesture.THINK,
                                        null,
                                        to,
                                        null)));
    }

    /** 보여 달라는 상품으로 넘긴다. 이미 그 상품이면 다음 이야기를 한다. */
    private Say show(
            Long productId, ReplyTo to, List<BroadcastProduct> products, Predicate<String> voiced) {
        boolean already = position >= 0 && productId.equals(currentId());
        if (!already) {
            told.clear();
            position = order.indexOf(productId);
        }
        Say say =
                tell(
                        left(productId, products, voiced).orElseThrow(),
                        products,
                        voiced,
                        Emotion.HAPPY,
                        Gesture.SHOW);
        return new Say(
                say.text(),
                say.emotion(),
                say.gesture(),
                productId,
                to,
                already ? null : productId);
    }

    private Optional<Say> fromScript(
            String text,
            Long mentioned,
            ReplyTo to,
            List<BroadcastProduct> products,
            Predicate<String> voiced) {
        List<Story> answers =
                stories.stream()
                        .filter(story ->
                                story.productId() != null || isCommon(story) || saysAi(story))
                        .toList();
        return AiAnswerFinder.find(text, answers, mentioned, currentId())
                .map(found -> {
                    Say say =
                            say(
                                    found.story(),
                                    pick(found.story(), found.words(), products, voiced),
                                    products,
                                    Emotion.RELAXED,
                                    Gesture.NOD);
                    return new Say(
                            about(found.story(), mentioned, products) + say.text(),
                            say.emotion(),
                            say.gesture(),
                            say.productId(),
                            to,
                            null);
                });
    }

    /** 이 이야기들에는 한 번도 나오지 않지만 상품 설명에 적힌 것을 물으면 그 줄을 그대로 읽는다. */
    private Optional<Say> fromDescription(
            String text, Long mentioned, ReplyTo to, List<Story> stories) {
        List<String> nouns =
                AiAnswerFinder.nouns(text).stream()
                        .filter(noun ->
                                stories.stream()
                                        .flatMap(story -> story.examples().stream())
                                        .noneMatch(example -> example.contains(noun)))
                        .toList();
        Long about = mentioned != null ? mentioned : currentId();
        return Optional.ofNullable(about).map(descriptions::get).stream()
                .flatMap(String::lines)
                .filter(line -> !line.startsWith("■"))
                .filter(line -> nouns.stream().anyMatch(line::contains))
                .findFirst()
                .map(line ->
                        new Say(
                                WRITTEN.formatted(line.replaceAll("^[- ]+|[. ]+$", "")),
                                Emotion.RELAXED,
                                Gesture.SHOW,
                                about,
                                to,
                                null));
    }

    /** 잡담에 할 말. 알맞은 말을 방금 했으면 아무 때나 맞는 말로 하고, 그것도 방금 했으면 말하지 않는다. */
    private Optional<String> reply(Chat chat) {
        List<String> fitting =
                CHATTER.entrySet().stream()
                        .filter(reply -> reply.getKey().matcher(chat.body()).find())
                        .findFirst()
                        .map(Map.Entry::getValue)
                        .orElse(List.of());
        return Stream.concat(fitting.stream(), SMALL_TALK.stream())
                .filter(text -> isLongAgo(text, AGAIN_IN_CHAT))
                .findFirst();
    }

    private Say smallTalk(Chat chat, String reply) {
        saidAt.put(reply, now);
        return new Say(
                reply,
                Emotion.HAPPY,
                WELCOME.contains(reply) ? Gesture.GREET : Gesture.NOD,
                null,
                new ReplyTo(chat.nickname(), chat.body()),
                null);
    }

    /** 오래전에 말한 것부터, 같으면 소리를 만들어 둔 것부터. */
    private String longestAgo(List<String> texts, Predicate<String> voiced) {
        String text =
                texts.stream()
                        .min(
                                Comparator.comparing(this::lastSaid)
                                        .thenComparing(t -> !voiced.test(t)))
                        .orElseThrow();
        saidAt.put(text, now);
        return text;
    }

    private Instant lastSaid(String text) {
        return saidAt.getOrDefault(text, Instant.EPOCH);
    }

    private boolean isLongAgo(String text, Duration again) {
        return !lastSaid(text).plus(again).isAfter(now);
    }

    /** 지금 소개하는 상품에는 답이 없어 다른 상품의 이야기로 답할 때, 어느 상품인지 먼저 말한다. */
    private String about(Story story, Long mentioned, List<BroadcastProduct> products) {
        Long id = story.productId();
        if (id == null || id.equals(currentId()) || id.equals(mentioned)) {
            return "";
        }
        return products.stream()
                .filter(product -> product.id() == id)
                .findFirst()
                .map(product -> OTHER.formatted(product.name()))
                .orElse("");
    }

    /** 대본을 상품마다 차례로 말한다. 한 바퀴를 돌면 아직 안 한 예시로 다시 돈다. */
    private Optional<Say> goOn(List<BroadcastProduct> products, Predicate<String> voiced) {
        if (position >= 0) {
            Optional<Story> left = left(order.get(position), products, voiced);
            if (left.isPresent()) {
                return Optional.of(
                        tell(
                                left.get(),
                                products,
                                voiced,
                                Emotion.RELAXED,
                                isPrice(left.get()) ? Gesture.SHOW : Gesture.IDLE));
            }
            // 상품 하나를 마칠 때마다 배송이나 교환처럼 모두에게 맞는 이야기를 하나 끼운다.
            Optional<Story> common =
                    stories.stream()
                            .filter(this::isCommon)
                            .filter(this::isLeft)
                            .min(Comparator.comparing(this::lastTold))
                            .filter(story ->
                                    stories.stream()
                                            .noneMatch(s -> isCommon(s) && told.contains(s.id())));
            if (common.isPresent()) {
                return Optional.of(
                        tell(common.get(), products, voiced, Emotion.RELAXED, Gesture.NOD));
            }
        }
        told.clear();
        for (int i = 1; i <= order.size(); i++) {
            int next = (position + i) % order.size();
            if (left(order.get(next), products, voiced).isPresent()) {
                position = next;
                return Optional.of(introduce(order.get(next), products, voiced));
            }
        }
        // 모두 말한 지 얼마 안 됐다. 같은 말을 되풀이하느니 손님의 글을 기다린다.
        return Optional.empty();
    }

    private Say introduce(Long next, List<BroadcastProduct> products, Predicate<String> voiced) {
        // "이제 구스다운을 볼 차례예요"처럼 다음 상품을 부르는 말이 있으면 그 말로 넘긴다.
        Optional<Say> moving =
                situation(MOVING)
                        .flatMap(story ->
                                story.examples().stream()
                                        .filter(example ->
                                                next.equals(mentioned(example, products)))
                                        .filter(example -> isLongAgo(example, AGAIN))
                                        .findFirst()
                                        .map(example ->
                                                say(
                                                        story,
                                                        example,
                                                        products,
                                                        Emotion.HAPPY,
                                                        Gesture.SHOW)));
        Say say =
                moving.orElseGet(() ->
                        tell(
                                left(next, products, voiced).orElseThrow(),
                                products,
                                voiced,
                                Emotion.HAPPY,
                                Gesture.SHOW));
        return new Say(say.text(), say.emotion(), say.gesture(), next, null, next);
    }

    /** 이 상품에서 아직 말하지 않은 첫 이야기. 소리를 만들어 둔 말이 있는 이야기가 앞선다. */
    private Optional<Story> left(
            Long productId, List<BroadcastProduct> products, Predicate<String> voiced) {
        return stories.stream()
                .filter(story -> productId.equals(story.productId()))
                .filter(this::isLeft)
                .min(
                        Comparator.comparing(story ->
                                story.examples().stream()
                                        .filter(example -> isLongAgo(example, AGAIN))
                                        .map(example -> priced(example, productId, products))
                                        .noneMatch(voiced)));
    }

    private boolean isLeft(Story story) {
        return !told.contains(story.id())
                && story.examples().stream().anyMatch(example -> isLongAgo(example, AGAIN));
    }

    private Instant lastTold(Story story) {
        return story.examples().stream()
                .map(this::lastSaid)
                .max(Comparator.naturalOrder())
                .orElseThrow();
    }

    private static boolean saysAi(Story story) {
        return story.must().contains(AiScript.SAYS_AI);
    }

    private boolean isCommon(Story story) {
        return story.productId() == null
                && !saysAi(story)
                && Stream.of(CLOSING, SILENCE, MOVING, ONLY_WHEN_TRUE)
                        .noneMatch(topic -> topic.matcher(story.topic()).find());
    }

    /** 제목이 이 상황인 이야기. 꺼내는 때에는 다른 상황도 함께 적혀 있어 보지 않는다. */
    private Optional<Story> situation(Pattern topic) {
        return stories.stream()
                .filter(story -> story.productId() == null)
                .filter(story -> topic.matcher(story.topic()).find())
                .findFirst();
    }

    private static boolean isPrice(Story story) {
        return story.must().contains(AiScript.SAYS_PRICE);
    }

    private Say tell(
            Story story,
            List<BroadcastProduct> products,
            Predicate<String> voiced,
            Emotion emotion,
            Gesture gesture) {
        return say(story, pick(story, List.of(), products, voiced), products, emotion, gesture);
    }

    private Say say(
            Story story,
            String example,
            List<BroadcastProduct> products,
            Emotion emotion,
            Gesture gesture) {
        told.add(story.id());
        saidAt.put(example, now);
        return new Say(
                priced(example, story.productId(), products),
                emotion,
                gesture,
                story.productId(),
                null,
                null);
    }

    /** 물은 낱말이 든 예시부터, 그다음은 말한 지 오래된 예시부터. 같으면 소리를 미리 만들어 둔 것이 앞선다. */
    private String pick(
            Story story,
            List<String> words,
            List<BroadcastProduct> products,
            Predicate<String> voiced) {
        return story.examples().stream()
                .min(
                        Comparator.comparing((String example) ->
                                        words.stream().noneMatch(example::contains))
                                .thenComparing(this::lastSaid)
                                .thenComparing(example ->
                                        !voiced.test(priced(example, story.productId(), products))))
                .orElseThrow();
    }

    /** 가격은 대본이 아니라 말하는 때의 상품에서 읽는다(R-405). */
    private static String priced(String example, Long productId, List<BroadcastProduct> products) {
        return products.stream()
                .filter(product -> productId != null && product.id() == productId)
                .findFirst()
                .map(product -> example.replace(AiScript.PRICE, "%,d원".formatted(product.price())))
                .orElse(example);
    }

    private static String stock(BroadcastProduct product) {
        int left = product.options().stream().mapToInt(BroadcastProduct.Option::stock).sum();
        return left == 0
                ? "%s, 지금은 다 팔렸어요.".formatted(product.name())
                : "%s, 지금 %,d개 남아 있어요.".formatted(product.name(), left);
    }

    /** 글에서 이름을 말한 상품. "구스다운 롱패딩"과 "덕다운 롱패딩"이 함께 있으면 둘을 가르는 말만 본다. 둘을 함께 말했으면 어느 하나의 이야기가 아니다. */
    private static Long mentioned(String text, List<BroadcastProduct> products) {
        Set<Long> mentioned = new HashSet<>();
        for (BroadcastProduct product : products) {
            for (String word : product.name().split(" ")) {
                boolean shared =
                        products.stream()
                                .anyMatch(other ->
                                        other.id() != product.id() && other.name().contains(word));
                String called = word.length() >= 4 ? word.substring(0, 2) : word;
                if (!shared && word.length() >= 2 && text.contains(called)) {
                    mentioned.add(product.id());
                }
            }
        }
        return mentioned.size() == 1 ? mentioned.iterator().next() : null;
    }

    /** 상품 이름을 뺀 글. "구스다운 주머니 있어요?"는 주머니를 물은 것이다. 이름만 말했으면 그대로 둔다. */
    private static String withoutNames(String text, List<BroadcastProduct> products) {
        String rest = text;
        for (BroadcastProduct product : products) {
            for (String word : product.name().split(" ")) {
                rest = rest.replace(word, " ");
            }
        }
        return AiAnswerFinder.asksAboutProduct(rest) || !AiAnswerFinder.nouns(rest).isEmpty()
                ? rest
                : text;
    }

    private Long nextId() {
        return order.isEmpty() ? null : order.get((position + 1) % order.size());
    }

    /** 지금 소개하는 상품. 첫인사를 하는 동안에는 곧 소개할 첫 상품이다. */
    private Long currentId() {
        return order.isEmpty() ? null : order.get(Math.max(position, 0));
    }
}
