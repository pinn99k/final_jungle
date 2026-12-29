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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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

    /** 임시. 인사에 답한 뒤 이만큼은 다른 인사에 답하지 않는다. */
    private static final Duration GREETED = Duration.ofSeconds(60);

    /** 임시. 채팅이 몰려도 상품 소개가 멈추지 않게, 잇달아 이만큼 답하면 대본을 한마디 한다. */
    private static final int ANSWERS_IN_A_ROW = 2;

    static final String UNKNOWN = "그건 저도 잘 모르겠어요. 아는 척은 안 할게요.";
    static final String WELCOME = "어서 오세요, 반가워요. 편하게 보시다가 궁금한 건 채팅으로 물어봐 주세요.";

    private static final String FIXED = "가격은 제가 못 바꿔요. %s, 지금 %,d원이에요.";
    private static final String OTHER = "%s 이야기예요. ";

    private static final Pattern HELLO = Pattern.compile("안녕|하이|반가|ㅎㅇ|왔어요|왔습니다");
    private static final Pattern STOCK = Pattern.compile("재고|남았|남아|품절|매진");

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
    private final Map<String, Integer> saidStories = new HashMap<>();
    private final Map<String, Integer> saidTexts = new HashMap<>();
    private final Deque<Asked> waiting = new ArrayDeque<>();

    private boolean greeted;
    private int answered;
    private int round;
    private int position = -1;
    private boolean saidCommon;
    private Instant lastHeard;
    private Instant lastWelcome = Instant.EPOCH;

    /**
     * @param greeted 이미 진행하던 방송을 서버가 다시 켜져 이어받으면 인사를 되풀이하지 않는다
     */
    AiHost(AiScript script, boolean greeted, Instant now) {
        this.stories = script.stories().stream().filter(story -> !story.removed()).toList();
        this.order =
                stories.stream().map(Story::productId).filter(Objects::nonNull).distinct().toList();
        this.greeted = greeted;
        this.lastHeard = now;
    }

    void hear(List<Chat> chats, Instant now) {
        for (Chat chat : chats) {
            lastHeard = now;
            if (AiAnswerFinder.isQuestion(chat.body())
                    || HELLO.matcher(chat.body()).find()
                    || BARGAIN.matcher(chat.body()).find()
                    || STOCK.matcher(chat.body()).find()) {
                waiting.add(new Asked(chat, now));
            }
        }
    }

    /** 다음 한마디. 대본에 할 말이 하나도 없으면 비어 있다. */
    Optional<Say> next(List<BroadcastProduct> products, Predicate<String> voiced, Instant now) {
        if (!greeted) {
            greeted = true;
            Optional<Story> hello =
                    stories.stream().filter(s -> s.must().contains(AiScript.SAYS_AI)).findFirst();
            if (hello.isPresent()) {
                return Optional.of(
                        tell(hello.get(), products, voiced, Emotion.HAPPY, Gesture.GREET));
            }
        }
        while (!waiting.isEmpty() && answered < ANSWERS_IN_A_ROW) {
            Asked asked = waiting.poll();
            if (asked.at().plus(STALE).isAfter(now)) {
                Optional<Say> answer = answer(asked.chat(), products, voiced, now);
                if (answer.isPresent()) {
                    answered++;
                    return answer;
                }
            }
        }
        answered = 0;
        if (lastHeard.plus(QUIET).isBefore(now)) {
            lastHeard = now;
            Optional<Story> silence = situation(SILENCE);
            if (silence.isPresent()) {
                return Optional.of(
                        tell(silence.get(), products, voiced, Emotion.HAPPY, Gesture.THINK));
            }
        }
        return goOn(products, voiced);
    }

    /** 방송을 끝낼 때의 인사. */
    Optional<Say> goodbye(List<BroadcastProduct> products, Predicate<String> voiced) {
        return situation(CLOSING)
                .map(story -> tell(story, products, voiced, Emotion.HAPPY, Gesture.BOW));
    }

    private Optional<Say> answer(
            Chat chat, List<BroadcastProduct> products, Predicate<String> voiced, Instant now) {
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
        if (!AiAnswerFinder.isQuestion(text)) {
            if (lastWelcome.plus(GREETED).isAfter(now)) {
                return Optional.empty();
            }
            lastWelcome = now;
            return Optional.of(new Say(WELCOME, Emotion.HAPPY, Gesture.GREET, null, to, null));
        }
        return Optional.of(
                AiAnswerFinder.find(text, stories, mentioned, currentId())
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
                        })
                        .orElseGet(() ->
                                new Say(UNKNOWN, Emotion.SAD, Gesture.THINK, null, to, null)));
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

    /** 대본을 상품마다 차례로 말한다. 한 바퀴를 돌면 다른 예시로 다시 돈다. */
    private Optional<Say> goOn(List<BroadcastProduct> products, Predicate<String> voiced) {
        if (order.isEmpty()) {
            return Optional.empty();
        }
        if (position >= 0) {
            Optional<Story> left =
                    stories.stream()
                            .filter(story -> order.get(position).equals(story.productId()))
                            .filter(this::isLeft)
                            .findFirst();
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
                            .findFirst()
                            .filter(story -> !saidCommon);
            if (common.isPresent()) {
                saidCommon = true;
                return Optional.of(
                        tell(common.get(), products, voiced, Emotion.RELAXED, Gesture.NOD));
            }
        }
        return Optional.of(moveOn(products, voiced));
    }

    private Say moveOn(List<BroadcastProduct> products, Predicate<String> voiced) {
        position++;
        saidCommon = false;
        if (position == order.size()) {
            position = 0;
            round++;
        }
        Long next = order.get(position);
        // "이제 구스다운을 볼 차례예요"처럼 다음 상품을 부르는 말이 있으면 그 말로 넘긴다.
        Optional<Say> moving =
                situation(MOVING)
                        .flatMap(story ->
                                story.examples().stream()
                                        .filter(example ->
                                                next.equals(mentioned(example, products)))
                                        .filter(example -> !saidTexts.containsKey(example))
                                        .findFirst()
                                        .map(example ->
                                                say(
                                                        story,
                                                        example,
                                                        products,
                                                        Emotion.HAPPY,
                                                        Gesture.SHOW)));
        Say say =
                moving.orElseGet(() -> {
                    Story first =
                            stories.stream()
                                    .filter(story -> next.equals(story.productId()))
                                    .filter(this::isLeft)
                                    .findFirst()
                                    .orElseGet(() ->
                                            stories.stream()
                                                    .filter(story -> next.equals(story.productId()))
                                                    .findFirst()
                                                    .orElseThrow());
                    return tell(first, products, voiced, Emotion.HAPPY, Gesture.SHOW);
                });
        return new Say(say.text(), say.emotion(), say.gesture(), next, null, next);
    }

    private boolean isLeft(Story story) {
        return saidStories.getOrDefault(story.id(), 0) <= round;
    }

    private boolean isCommon(Story story) {
        return story.productId() == null
                && !story.must().contains(AiScript.SAYS_AI)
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
        saidStories.merge(story.id(), 1, Integer::sum);
        saidTexts.merge(example, 1, Integer::sum);
        return new Say(
                priced(example, story.productId(), products),
                emotion,
                gesture,
                story.productId(),
                null,
                null);
    }

    /** 물은 낱말이 든 예시부터, 그다음은 덜 말한 예시부터. 같으면 소리를 미리 만들어 둔 것이 앞선다. */
    private String pick(
            Story story,
            List<String> words,
            List<BroadcastProduct> products,
            Predicate<String> voiced) {
        return story.examples().stream()
                .min(
                        Comparator.comparing((String example) ->
                                        words.stream().noneMatch(example::contains))
                                .thenComparing(example -> saidTexts.getOrDefault(example, 0))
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

    /** 글에서 이름을 말한 상품. "구스다운 롱패딩"과 "덕다운 롱패딩"이 함께 있으면 둘을 가르는 말만 본다. */
    private static Long mentioned(String text, List<BroadcastProduct> products) {
        for (BroadcastProduct product : products) {
            for (String word : product.name().split(" ")) {
                boolean shared =
                        products.stream()
                                .anyMatch(other ->
                                        other.id() != product.id() && other.name().contains(word));
                String called = word.length() >= 4 ? word.substring(0, 2) : word;
                if (!shared && word.length() >= 2 && text.contains(called)) {
                    return product.id();
                }
            }
        }
        return null;
    }

    private Long currentId() {
        return position < 0 ? null : order.get(position);
    }
}
