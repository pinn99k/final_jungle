package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiHost.Chat;
import com.tcomuse.broadcast.AiHost.Say;
import com.tcomuse.broadcast.AiHostVoices.Voice;
import com.tcomuse.global.realtime.RealtimeMessage;
import com.tcomuse.global.realtime.RealtimePublisher;
import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.product.ProductSheet;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 켜진 AI 방송을 진행한다. 한마디가 끝나면 다음 말을 골라 보는 모두에게 보낸다.
 *
 * <p>임시(#315): 진행 상황이 이 서버의 메모리에 있어, 서버를 두 대로 늘리면 두 곳에서 서로 다른 말을 한다. 그 전에 한 곳만 진행하게 해야 한다.
 */
@Component
@ConditionalOnProperty("app.ai-broadcast.auto-start")
class AiHostRunner {

    /** AI 방송 한 편의 길이. */
    static final Duration SHOW = Duration.ofMinutes(40);

    /** 임시. 말과 말 사이의 숨. */
    private static final long BREATH_MS = 700;

    /** 임시. 소리가 없는 문장을 화면이 읽는 데 걸리는 시간. 실제로 읽는 빠르기는 브라우저마다 다르다. */
    private static final long MS_PER_LETTER = 150;

    private static final long SHORTEST_MS = 2_500;

    private static final Pattern SENTENCE_END = Pattern.compile("[.?!](?= )");

    private static final Logger log = LoggerFactory.getLogger(AiHostRunner.class);

    /** 진행 중인 방송 하나. */
    private static final class Show {
        final AiHost host;
        long lastChatId;
        Instant nextAt = Instant.EPOCH;
        Instant saidAt = Instant.EPOCH;
        String lineId;
        boolean closing;

        /** 하던 말을 끊고 손님에게 답해도 되는 때. */
        List<Instant> cuts = List.of();

        Show(AiHost host, long lastChatId) {
            this.host = host;
            this.lastChatId = lastChatId;
        }
    }

    private final AiBroadcastStore store;
    private final BroadcastProductStore products;
    private final ProductCatalogQuery catalog;
    private final BroadcastHostService hosts;
    private final AiHostVoices voices;
    private final AiHostStage stage;
    private final RealtimePublisher publisher;

    private final Map<Long, Show> shows = new HashMap<>();

    AiHostRunner(
            AiBroadcastStore store,
            BroadcastProductStore products,
            ProductCatalogQuery catalog,
            BroadcastHostService hosts,
            AiHostVoices voices,
            AiHostStage stage,
            RealtimePublisher publisher) {
        this.store = store;
        this.products = products;
        this.catalog = catalog;
        this.hosts = hosts;
        this.voices = voices;
        this.stage = stage;
        this.publisher = publisher;
    }

    /** 임시. 글을 알아채고 끊긴 자리에서 바로 이어 말하도록 1초에 다섯 번 본다. */
    @Scheduled(fixedDelay = 200)
    void run() {
        Instant now = Instant.now();
        List<AiBroadcastStore.OnAir> onAir = store.findOnAir();
        for (AiBroadcastStore.OnAir broadcast : onAir) {
            try {
                step(broadcast, now);
            } catch (RuntimeException e) {
                // 하나가 막혀도 나머지는 진행한다. 막힌 것은 다음 차례에 다시 한다.
                log.error("AI 방송을 진행하지 못함: broadcastId={}", broadcast.broadcastId(), e);
            }
        }
        // 끝난 방송은 잊는다. 진행자가 끝낸 것도, 기업이 끝낸 것도 여기로 온다.
        List<Long> live = onAir.stream().map(AiBroadcastStore.OnAir::broadcastId).toList();
        shows.keySet().stream().filter(id -> !live.contains(id)).forEach(stage::clear);
        shows.keySet().retainAll(live);
    }

    private void step(AiBroadcastStore.OnAir broadcast, Instant now) {
        long id = broadcast.broadcastId();
        Show show = shows.computeIfAbsent(id, unused -> open(broadcast, now));
        List<Chat> chats = store.findChats(id, show.lastChatId);
        if (!chats.isEmpty()) {
            show.lastChatId = chats.getLast().id();
            show.host.hear(chats, now).ifPresent(chat -> notice(id, show, chat, now));
        }
        if (now.isBefore(show.nextAt)) {
            return;
        }
        if (show.closing) {
            hosts.end(id, broadcast.companyId());
            return;
        }
        List<BroadcastProduct> onSale = products.findAll(id);
        show.closing = broadcast.startedAt().plus(SHOW).isBefore(now);
        Optional<Say> say =
                show.closing
                        ? show.host.goodbye(onSale, this::isVoiced)
                        : show.host.next(onSale, this::isVoiced, now);
        say.ifPresent(next -> speak(broadcast, show, next, now));
    }

    /** 글을 보자마자 알아챈 티를 내고, 하던 말은 다음 쉬는 곳에서 끊는다. */
    private void notice(long id, Show show, Chat chat, Instant now) {
        Optional<Instant> cut =
                show.cuts.stream()
                        .filter(at -> at.isAfter(now) && at.isBefore(show.nextAt))
                        .findFirst();
        cut.ifPresent(at -> show.nextAt = at);
        Long stopAfterMs = cut.map(at -> Duration.between(show.saidAt, at).toMillis()).orElse(null);
        publisher.toBroadcast(
                new RealtimeMessage(
                        "HOST_NOTICED",
                        id,
                        new HostNotice(chat.nickname(), chat.body(), show.lineId, stopAfterMs)));
    }

    private Show open(AiBroadcastStore.OnAir broadcast, Instant now) {
        long id = broadcast.broadcastId();
        AiScript script = store.find(id).orElseThrow().script();
        // 서버가 다시 켜져 이어받은 방송이다. 그 전에 온 글에는 답하지 않는다.
        boolean resumed = broadcast.startedAt().plusSeconds(60).isBefore(now);
        return new Show(
                new AiHost(script, descriptions(id), resumed, now),
                resumed ? store.findLastChatId(id) : 0);
    }

    private Map<Long, String> descriptions(long broadcastId) {
        return products.findAll(broadcastId).stream()
                .map(product -> catalog.findSheet(product.id()))
                .filter(sheet -> sheet.description() != null)
                .collect(Collectors.toMap(ProductSheet::id, ProductSheet::description));
    }

    private void speak(AiBroadcastStore.OnAir broadcast, Show show, Say say, Instant now) {
        if (say.introduce() != null) {
            hosts.introduce(broadcast.broadcastId(), broadcast.companyId(), say.introduce());
        }
        Optional<Voice> voice = voices.find(say.text());
        long duration =
                voice.map(Voice::durationMs)
                        .orElse(Math.max(SHORTEST_MS, say.text().length() * MS_PER_LETTER));
        HostLine line =
                new HostLine(
                        UUID.randomUUID().toString(),
                        say.text(),
                        voice.map(Voice::url).orElse(null),
                        now.toEpochMilli(),
                        duration,
                        say.emotion(),
                        say.gesture(),
                        say.productId(),
                        say.replyTo());
        show.lineId = line.id();
        show.saidAt = now;
        show.nextAt = now.plusMillis(duration + BREATH_MS);
        // 손님에게 답하는 말은 끝까지 한다.
        show.cuts =
                say.replyTo() != null
                        ? List.of()
                        : voice
                                .map(Voice::pauses)
                                .orElseGet(() -> sentenceEnds(say.text()))
                                .stream()
                                .map(now::plusMillis)
                                .toList();
        stage.put(broadcast.broadcastId(), line);
        if (say.replyTo() != null) {
            stage.addReply(
                    broadcast.broadcastId(),
                    new HostReply(
                            line.id(), show.lastChatId, say.replyTo().nickname(), say.text()));
        }
        publisher.toBroadcast(new RealtimeMessage("HOST_LINE", broadcast.broadcastId(), line));
    }

    /** 문장이 끝나는 곳(ms). 소리가 없는 말은 글자 수로 짐작한다. */
    private static List<Long> sentenceEnds(String text) {
        return SENTENCE_END.matcher(text).results().map(end -> end.end() * MS_PER_LETTER).toList();
    }

    private boolean isVoiced(String text) {
        return voices.find(text).isPresent();
    }
}
