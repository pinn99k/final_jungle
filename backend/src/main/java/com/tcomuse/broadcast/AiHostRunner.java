package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiBroadcastStore.Hosted;
import com.tcomuse.broadcast.AiBroadcastStore.Said;
import com.tcomuse.broadcast.AiBroadcastStore.Sold;
import com.tcomuse.broadcast.AiHostEngine.Beat;
import com.tcomuse.broadcast.AiHostEngine.Event;
import com.tcomuse.broadcast.AiHostEngine.News;
import com.tcomuse.broadcast.AiHostEngine.Option;
import com.tcomuse.broadcast.AiHostEngine.Prepare;
import com.tcomuse.broadcast.AiHostEngine.Pulse;
import com.tcomuse.broadcast.AiHostEngine.State;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 방송과 AI 진행자(ai-engine)를 잇는다. 0.5초마다 방송에서 생긴 일을 알려 주고, 그사이 진행자가 한 말을 보는 모두에게 보낸다. 무엇을 말할지는
 * ai-engine이 정한다.
 *
 * <p>임시(#315): 진행 상황이 이 서버의 메모리에 있어, 서버를 두 대로 늘리기 전에 한 곳만 묻게 해야 한다.
 */
@Component
@ConditionalOnExpression("${app.ai-broadcast.auto-start} or ${app.ai-broadcast.trial}")
class AiHostRunner {

    /** AI 방송 한 편의 길이. */
    static final Duration SHOW = Duration.ofMinutes(40);

    /** 임시. 시작하기 이만큼 전부터 첫 이야기와 품절 말의 소리를 만들어 둔다. */
    static final Duration AHEAD = Duration.ofMinutes(5);

    /**
     * 임시. 말이 정해진 때부터 손님의 화면이 시작하는 때까지. 묻는 간격(0.5초), 소식이 가는 시간, 소리를 받는 시간을 더한 것보다 길어야 소리와 그림이 함께
     * 시작한다.
     */
    static final long LEAD_MS = 1_200;

    /** 임시. 진행자가 고장 나면 이만큼 쉬었다가 처음부터 다시 준비시킨다. */
    static final Duration AGAIN = Duration.ofSeconds(30);

    /** 임시. 방송 중에 이만큼 말이 없으면 방송을 끝낸다. 하루 상한에 닿아 아무도 말하지 않는 방송이 남지 않게 한다. */
    static final Duration SILENT = Duration.ofMinutes(5);

    /** 임시. 보는 사람이 이만큼 없으면 방송을 끝낸다. 듣는 사람이 없어도 AI를 부르는 돈은 나간다. */
    static final Duration ALONE = Duration.ofMinutes(5);

    /** 임시. 마지막 인사가 밀려도 {@link #SHOW}를 이만큼 넘기면 끝낸다. */
    static final Duration OVERTIME = Duration.ofMinutes(5);

    /** 임시. 도중에 다시 준비할 때도 인사하고 마칠 시간은 준다. */
    private static final Duration SHORTEST = Duration.ofMinutes(2);

    /** 결제가 방금 끝난 주문만 다시 찾아본다. */
    private static final Duration JUST_SOLD = Duration.ofMinutes(1);

    private static final Logger log = LoggerFactory.getLogger(AiHostRunner.class);

    /** 진행 중인 방송 하나에 대해 마지막으로 알려 준 것. */
    private static final class Show {
        boolean prepared;
        Instant prepareAt = Instant.EPOCH;

        /** 이 서버가 방송 중인 것을 처음 본 때. 서버가 꺼져 있던 동안은 세지 않는다. */
        Instant liveSince;

        Instant spokeAt = Instant.EPOCH;
        Instant watchedAt = Instant.EPOCH;
        long seen;
        long lastChatId;
        int entered;
        Instant soldSince;
        final Set<Long> sold = new HashSet<>();
        Map<Long, List<Option>> options = Map.of();
        Map<Long, Integer> prices = Map.of();

        /** 손님의 글 번호마다 그 글에 한 답. */
        final Map<Long, HostReply> answers = new HashMap<>();

        boolean toldSounds;
        boolean lost;

        long turn;

        /** 답을 받지 못한 묶음. 들었는지 알 수 없어, 새 일을 모으지 않고 이것부터 그대로 다시 보낸다. */
        Batch waiting;
    }

    /** 한 번에 알리는 일과, 답을 받으면 적을 것. */
    private record Batch(
            long turn,
            List<Event> events,
            List<BroadcastProduct> onSale,
            long lastChatId,
            int entered,
            List<Long> sold,
            int trials) {}

    private final AiBroadcastStore store;
    private final BroadcastProductStore products;
    private final AiHostBriefing briefing;
    private final AiHostEngine engine;
    private final BroadcastHostService hosts;
    private final AiHostStage stage;
    private final RealtimePublisher publisher;
    private final AiTestEventService tests;
    private final AiTrialService trials;
    private final AiTrialStock trialStock;
    private final boolean autoStart;

    private final Map<Long, Show> shows = new HashMap<>();

    /**
     * @param autoStart 꺼져 있으면 시험 방송만 진행한다
     */
    AiHostRunner(
            AiBroadcastStore store,
            BroadcastProductStore products,
            AiHostBriefing briefing,
            AiHostEngine engine,
            BroadcastHostService hosts,
            AiHostStage stage,
            RealtimePublisher publisher,
            AiTestEventService tests,
            AiTrialService trials,
            AiTrialStock trialStock,
            @Value("${app.ai-broadcast.auto-start}") boolean autoStart) {
        this.store = store;
        this.products = products;
        this.briefing = briefing;
        this.engine = engine;
        this.hosts = hosts;
        this.stage = stage;
        this.publisher = publisher;
        this.tests = tests;
        this.trials = trials;
        this.trialStock = trialStock;
        this.autoStart = autoStart;
    }

    @Scheduled(fixedRate = 500, scheduler = "aiHostScheduler")
    void run() {
        run(Instant.now());
    }

    void run(Instant now) {
        if (!engine.isOn()) {
            return;
        }
        List<Hosted> hosted =
                store.findHosted(autoStart, now.minus(AiBroadcastStarter.LATEST), now.plus(AHEAD));
        for (Hosted broadcast : hosted) {
            Show show = shows.computeIfAbsent(broadcast.broadcastId(), id -> new Show());
            try {
                String over = over(broadcast, show, now);
                if (over == null) {
                    step(broadcast, show, now);
                } else {
                    hosts.end(broadcast.broadcastId(), broadcast.companyId());
                    log.warn("AI 방송을 끝냄: broadcastId={}, 까닭={}", broadcast.broadcastId(), over);
                }
                show.lost = false;
            } catch (RuntimeException e) {
                // 하나가 막혀도 나머지는 진행한다. 막힌 것은 다음 차례에 다시 묻고, 로그가 넘치지 않게 처음 한 번만 남긴다.
                if (!show.lost) {
                    log.warn("AI 진행자와 이야기하지 못함: broadcastId={}", broadcast.broadcastId(), e);
                }
                show.lost = true;
                // 지금도 준비돼 있는지 알 수 없다. 다시 준비됐다고 답할 때까지 방송을 켜지 않는다.
                stage.setReady(broadcast.broadcastId(), false);
            }
        }
        forgetExcept(hosted.stream().map(Hosted::broadcastId).collect(Collectors.toSet()));
    }

    private void step(Hosted broadcast, Show show, Instant now) {
        long id = broadcast.broadcastId();
        boolean live = broadcast.startedAt() != null;
        List<BroadcastProduct> onSale = trialStock.over(id, products.findAll(id));
        if (!show.prepared) {
            if (now.isBefore(show.prepareAt)) {
                return;
            }
            prepare(broadcast, show, onSale, now);
        }
        if (show.waiting == null) {
            show.waiting = gather(id, show, onSale, live, now);
        }
        Batch batch = show.waiting;
        Optional<Pulse> answer =
                engine.beat(id, new Beat(show.seen, batch.turn(), live, batch.events()));
        if (answer.isEmpty()) {
            log.warn("AI 진행자가 방송을 잊어 다시 준비시킴: broadcastId={}", id);
            show.prepared = false;
            show.prepareAt = now;
            stage.setReady(id, false);
            return;
        }
        show.waiting = null;
        remember(show, batch.onSale());
        show.lastChatId = batch.lastChatId();
        show.entered = batch.entered();
        show.sold.addAll(batch.sold());
        tests.told(id, batch.trials());
        react(broadcast, show, answer.get(), now);
    }

    /** 아직 알리지 않은 일을 한 번에 보낼 만큼 모은다. 넘치는 것은 다음 차례에 간다. 늦으면 안 되는 재고와 주문을 앞에, 많이 밀릴 수 있는 채팅을 뒤에 둔다. */
    private Batch gather(
            long id, Show show, List<BroadcastProduct> onSale, boolean live, Instant now) {
        List<Event> events = new ArrayList<>(changed(show, onSale));
        long lastChatId = show.lastChatId;
        int entered = show.entered;
        List<Sold> sold = List.of();
        List<Event> trials = List.of();
        if (live) {
            entered = Math.max(entered, store.countEntered(id));
            if (entered > show.entered) {
                events.add(Event.join(entered - show.entered));
            }
            sold =
                    store.findSold(id, latest(show.soldSince, now.minus(JUST_SOLD))).stream()
                            .filter(each -> !show.sold.contains(each.orderId()))
                            .limit(AiHostEngine.MOST_EVENTS - events.size())
                            .toList();
            sold.forEach(each -> events.add(Event.order(each.productId())));
            trials =
                    tests.waiting(id).stream()
                            .limit(AiHostEngine.MOST_EVENTS - events.size())
                            .toList();
            events.addAll(trials);
            List<Said> chats =
                    store.findChats(id, lastChatId, AiHostEngine.MOST_EVENTS - events.size());
            chats.forEach(chat -> events.add(Event.chat(chat.id(), chat.nickname(), chat.body())));
            if (!chats.isEmpty()) {
                lastChatId = chats.getLast().id();
            }
        }
        return new Batch(
                ++show.turn,
                events,
                onSale,
                lastChatId,
                entered,
                sold.stream().map(Sold::orderId).toList(),
                trials.size());
    }

    private void prepare(Hosted broadcast, Show show, List<BroadcastProduct> onSale, Instant now) {
        long id = broadcast.broadcastId();
        Instant startedAt = broadcast.startedAt();
        Duration length = broadcast.trial() ? AiTrial.LENGTH : SHOW;
        Duration left = startedAt == null ? length : length.minus(Duration.between(startedAt, now));
        // 받아 주지 않아도 0.5초마다 다시 보내지 않는다.
        show.prepareAt = now.plus(AGAIN);
        Prepare given = briefing.write(id, onSale, left.compareTo(SHORTEST) < 0 ? SHORTEST : left);
        show.seen = 0;
        show.turn = 0;
        show.waiting = null;
        show.soldSince = now;
        remember(show, onSale);
        // 서버가 다시 켜져 이어받은 방송이면, 그 전에 온 글과 손님에게는 답하지 않는다.
        boolean resumed = startedAt != null && startedAt.plusSeconds(60).isBefore(now);
        show.lastChatId = resumed ? store.findLastChatId(id) : 0;
        show.entered = resumed ? store.countEntered(id) : 0;
        // 답을 못 받아도 준비는 시작됐을 수 있다. 또 시키면 AI를 처음부터 다시 부르므로, 다음 차례에 이 방송을 아는지부터 묻는다.
        show.prepared = true;
        try {
            engine.prepare(id, given);
        } catch (RestClientResponseException e) {
            show.prepared = false;
            if (e instanceof HttpServerErrorException.ServiceUnavailable) {
                show.prepareAt = now; // 목소리를 여는 중이다. 몇 초면 된다
            }
            throw e;
        }
        log.info("AI 진행자를 준비시킴: broadcastId={}", id);
    }

    private static void remember(Show show, List<BroadcastProduct> onSale) {
        show.options =
                onSale.stream()
                        .collect(Collectors.toMap(BroadcastProduct::id, AiHostBriefing::options));
        show.prices =
                onSale.stream()
                        .collect(Collectors.toMap(BroadcastProduct::id, BroadcastProduct::price));
    }

    /** 재고와 값 가운데 지난번과 달라진 것. */
    private static List<Event> changed(Show show, List<BroadcastProduct> onSale) {
        List<Event> events = new ArrayList<>();
        for (BroadcastProduct product : onSale) {
            List<Option> options = AiHostBriefing.options(product);
            if (!options.equals(show.options.get(product.id()))) {
                events.add(Event.stock(product.id(), options));
            }
            Integer before = show.prices.get(product.id());
            if (before == null || before != product.price()) {
                events.add(Event.price(product.id(), product.price()));
            }
        }
        return events;
    }

    private void react(Hosted broadcast, Show show, Pulse pulse, Instant now) {
        long id = broadcast.broadcastId();
        stage.setReady(id, pulse.state() == State.READY);
        List<String> urls = pulse.preload().stream().map(key -> url(id, key)).toList();
        List<String> added = stage.prepare(id, urls);
        if (broadcast.startedAt() != null) {
            // 시작을 기다리던 화면은 그전에 만든 소리를 모른다. 처음에는 모두 알린다.
            List<String> news = show.toldSounds ? added : urls;
            show.toldSounds = true;
            if (!news.isEmpty()) {
                publisher.toBroadcast(new RealtimeMessage("HOST_SOUNDS", id, new Sounds(news)));
            }
        }
        for (News news : pulse.news()) {
            show.seen = Math.max(show.seen, news.seq());
            switch (news.type()) {
                case "line" -> speak(broadcast, show, news, now);
                case "cut" -> cut(id, news);
                case "reply" -> write(id, show, news);
                default -> log.warn("모르는 소식: {}", news.type());
            }
        }
        if (pulse.state() == State.BROKEN) {
            log.error("AI 진행자가 멈춤: broadcastId={}, 까닭={}", id, pulse.trouble());
            if (broadcast.trial()) {
                // 다시 준비하면 돈이 또 나간다. 왜 멈췄는지 보고 사람이 다시 누른다.
                trials.fail(id, AiTrial.End.HOST);
                return;
            }
            show.prepared = false;
            show.prepareAt = now.plus(AGAIN);
        }
        // 마지막 인사가 손님에게 다 들린 뒤에 끝낸다.
        if (pulse.state() == State.ENDED && stage.silentFrom(id).isBefore(now)) {
            if (broadcast.trial()) {
                trials.done(id);
            } else {
                hosts.end(id, broadcast.companyId());
            }
        }
    }

    /** 소식 {@code HOST_SOUNDS}에 담는 것. */
    record Sounds(List<String> urls) {}

    private void speak(Hosted broadcast, Show show, News news, Instant now) {
        long id = broadcast.broadcastId();
        HostLine line =
                new HostLine(
                        news.id(),
                        news.text(),
                        news.sounds().stream()
                                .map(sound -> new HostLine.Sound(url(id, sound.key()), sound.ms()))
                                .toList(),
                        LEAD_MS - news.agoMs(),
                        news.durationMs(),
                        news.faces(),
                        news.energy(),
                        news.gesture(),
                        news.productId(),
                        news.replyTo());
        if (broadcast.trial() && show.spokeAt.equals(Instant.EPOCH)) {
            trials.hear(id, now.plusMillis(line.startsInMs()));
        }
        show.spokeAt = now;
        stage.say(id, line, now);
        publisher.toBroadcast(new RealtimeMessage("HOST_LINE", id, line));
        if (news.replyTo() != null) {
            answer(id, show, news);
        }
        if (news.gesture() == HostLine.Gesture.SHOW && news.productId() != null) {
            hosts.introduce(id, broadcast.companyId(), news.productId());
        }
    }

    private void cut(long id, News news) {
        HostCut cut = new HostCut(news.id(), news.afterMs());
        stage.cut(id, cut);
        publisher.toBroadcast(new RealtimeMessage("HOST_CUT", id, cut));
    }

    /** 말로 한 답을 채팅에도 놓는다. 사이에 다른 말이 끼어도 같은 글에 한 답은 하나로 잇는다. */
    private void answer(long id, Show show, News news) {
        HostReply before =
                news.chatIds().stream()
                        .map(show.answers::get)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(null);
        // 끊긴 문장은 처음부터 다시 말한다. 채팅에는 이미 다 적혀 있다.
        if (before != null && before.body().contains(news.text())) {
            return;
        }
        HostReply reply =
                before == null
                        ? new HostReply(
                                news.id(),
                                lastOf(news, show),
                                List.of(news.replyTo().nickname()),
                                news.text(),
                                HostReply.By.HOST)
                        : new HostReply(
                                before.id(),
                                before.after(),
                                before.nicknames(),
                                before.body() + " " + news.text(),
                                HostReply.By.HOST);
        news.chatIds().forEach(chatId -> show.answers.put(chatId, reply));
        reply(id, reply);
    }

    private void write(long id, Show show, News news) {
        reply(
                id,
                new HostReply(
                        news.id(),
                        lastOf(news, show),
                        news.to(),
                        news.text(),
                        HostReply.By.MANAGER));
    }

    private static long lastOf(News news, Show show) {
        // 시험으로 보낸 글의 번호는 음수라 채팅에 없다. 그 답은 마지막 글 뒤에 놓는다.
        return news.chatIds().stream()
                .mapToLong(Long::longValue)
                .filter(chatId -> chatId > 0)
                .max()
                .orElse(show.lastChatId);
    }

    private void reply(long id, HostReply reply) {
        stage.reply(id, reply);
        publisher.toBroadcast(new RealtimeMessage("HOST_REPLY", id, reply));
    }

    /** 진행자가 마치지 않았어도 끝낼 까닭. 없으면 {@code null}이다. */
    private String over(Hosted broadcast, Show show, Instant now) {
        // 시험 방송은 AiTrialKeeper가 끝낸다.
        if (broadcast.startedAt() == null || broadcast.trial()) {
            return null;
        }
        if (show.liveSince == null) {
            show.liveSince = now;
        }
        Instant end = broadcast.startedAt().plus(SHOW);
        // 정한 시간이 지난 방송은 다시 준비시키지 않는다. 서버가 켜질 때마다 되살아나 돈이 나간다.
        if (!now.isBefore(show.prepared ? end.plus(OVERTIME) : end)) {
            return "정한 시간이 지남";
        }
        if (passed(latest(show.liveSince, show.spokeAt), SILENT, now)) {
            return "진행자가 말이 없음";
        }
        if (!alone(show, now)) {
            return null;
        }
        // 차례마다 묻지 않고, 마지막으로 본 때에서 정한 시간이 지났을 때만 다시 묻는다.
        show.watchedAt = store.findLastWatchedAt(broadcast.broadcastId()).orElse(Instant.EPOCH);
        return alone(show, now) ? "보는 사람이 없음" : null;
    }

    private static boolean alone(Show show, Instant now) {
        return passed(latest(show.liveSince, show.watchedAt), ALONE, now);
    }

    private static boolean passed(Instant since, Duration most, Instant now) {
        return !since.plus(most).isAfter(now);
    }

    /** 끝난 방송은 잊는다. 진행자가 끝낸 것도, 기업이 끝내거나 취소한 것도 여기로 온다. */
    private void forgetExcept(Set<Long> hosted) {
        List<Long> over = shows.keySet().stream().filter(id -> !hosted.contains(id)).toList();
        for (long id : over) {
            shows.remove(id);
            stage.clear(id);
            tests.forget(id);
            try {
                engine.stop(id);
            } catch (RuntimeException e) {
                // 묻지 않으면 ai-engine이 1분 뒤에 스스로 버린다.
                log.warn("AI 진행자를 멈추지 못함: broadcastId={}", id);
            }
        }
    }

    private static String url(long broadcastId, String key) {
        return "/api/broadcasts/%d/host-sounds/%s".formatted(broadcastId, key);
    }

    private static Instant latest(Instant one, Instant other) {
        return one.isAfter(other) ? one : other;
    }
}
