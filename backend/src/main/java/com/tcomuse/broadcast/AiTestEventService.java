package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiHostEngine.Event;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 시험용(#315, 임시). 맡긴 기업이 방송 중에 일부러 일을 일으켜 진행자가 어떻게 말하는지 본다. 주문, 채팅, 가격의 표에는 남기지 않고 진행자에게만 알린다. 재고는
 * 여기서 하지 않고 기업이 쓰는 재고 바꾸기로 정말 바꾼다.
 */
@Service
class AiTestEventService {

    enum Kind {
        ORDER(5),
        ORDER_RUSH(5),
        JOIN_RUSH(5),
        /** 답마다 AI를 불러 돈이 나간다. */
        CHAT_RUSH(20),
        DISCOUNT(5),
        DISCOUNT_END(5);

        /** 임시. 같은 것을 다시 누르기까지 쉬는 시간. */
        private final Duration rest;

        Kind(int seconds) {
            this.rest = Duration.ofSeconds(seconds);
        }
    }

    record Question(String nickname, String text) {}

    /**
     * 진행자에게 알린 것.
     *
     * @param questions 댓글 몰림에서 물은 것. 채팅 목록에는 나오지 않는다
     * @param price 할인에서 알린 값. 화면과 주문의 값은 그대로다
     * @param restSeconds 이만큼 지나야 같은 것을 다시 누를 수 있다
     */
    record Sent(List<Question> questions, Integer price, long restSeconds) {}

    /** 임시. 진행자는 1분 안에 셋이 넘으면 몰린다고 한다. */
    private static final int ORDERS = 5;

    private static final int VIEWERS = 20;

    private static final int OFF_PERCENT = 20;

    /** 임시. 어떤 상품에도 물을 수 있는 것. */
    private static final List<Question> QUESTIONS =
            List.of(
                    new Question("모카", "이거 집에서 빨아도 돼요?"),
                    new Question("유과", "지금 얼마예요?"),
                    new Question("봄동", "선물로 줘도 괜찮을까요?"),
                    new Question("연근", "어떤 사람한테 잘 맞아요?"),
                    new Question("단비", "솔이 님은 둘 중에 뭐가 더 좋아요?"));

    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final AiHostStage stage;
    private final boolean on;

    /** 다음 차례에 진행자에게 알릴 것. 방송 번호로 찾는다. */
    private final Map<Long, List<Event>> waiting = new HashMap<>();

    private final Map<Long, Map<Kind, Instant>> pressed = new HashMap<>();

    /** 진짜 채팅의 번호(양수)와 겹치지 않게 아래로 센다. 이 서버만 다시 켜도 앞의 번호를 다시 쓰지 않게 지금 시각에서 시작한다. */
    private long lastChatId = -Instant.now().toEpochMilli();

    AiTestEventService(
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            AiHostStage stage,
            @Value("${app.ai-broadcast.auto-start}") boolean autoStart,
            @Value("${app.ai-broadcast.test-events}") boolean testEvents) {
        this.broadcasts = broadcasts;
        this.products = products;
        this.stage = stage;
        this.on = autoStart && testEvents;
    }

    boolean isOn() {
        return on;
    }

    Sent send(long companyId, long broadcastId, Kind kind, Long productId, Instant now) {
        if (!on) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "시험을 켜지 않은 서버입니다.");
        }
        Broadcast broadcast =
                broadcasts
                        .findByIdAndHostId(broadcastId, companyId)
                        .filter(Broadcast::isAiHosted)
                        .orElseThrow(() ->
                                new BusinessException(
                                        ErrorCode.NOT_FOUND, "AI에게 맡긴 방송을 찾을 수 없습니다."));
        return send(broadcast, kind, productId, now);
    }

    /** 누가 해도 되는지는 부르는 쪽이 확인한다. */
    Sent send(Broadcast broadcast, Kind kind, Long productId, Instant now) {
        long broadcastId = broadcast.getId();
        if (broadcast.getStatus() != BroadcastStatus.LIVE || !stage.isOn(broadcastId)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "AI 진행자가 방송하는 동안에만 시험할 수 있습니다.");
        }
        BroadcastProduct product = null;
        if (kind != Kind.JOIN_RUSH && kind != Kind.CHAT_RUSH) {
            product =
                    products.findAll(broadcastId).stream()
                            .filter(each -> productId != null && each.id() == productId)
                            .findFirst()
                            .orElseThrow(() ->
                                    new BusinessException(
                                            ErrorCode.NOT_FOUND, "이 방송에서 팔지 않는 상품입니다."));
        }
        return queue(broadcastId, kind, product, now);
    }

    private synchronized Sent queue(
            long broadcastId, Kind kind, BroadcastProduct product, Instant now) {
        Map<Kind, Instant> before =
                pressed.computeIfAbsent(broadcastId, id -> new EnumMap<>(Kind.class));
        Instant last = before.get(kind);
        if (last != null && now.isBefore(last.plus(kind.rest))) {
            throw new BusinessException(ErrorCode.TOO_MANY_ATTEMPTS, "방금 눌렀습니다. 잠시 뒤 다시 눌러 주세요.");
        }
        before.put(kind, now);
        List<Event> events = waiting.computeIfAbsent(broadcastId, id -> new ArrayList<>());
        List<Question> questions = List.of();
        Integer price = null;
        switch (kind) {
            case ORDER -> events.add(Event.order(product.id()));
            case ORDER_RUSH ->
                    events.addAll(Collections.nCopies(ORDERS, Event.order(product.id())));
            case JOIN_RUSH -> events.add(Event.join(VIEWERS));
            case CHAT_RUSH -> {
                questions = QUESTIONS;
                questions.forEach(
                        each -> events.add(Event.chat(--lastChatId, each.nickname(), each.text())));
            }
            case DISCOUNT -> price = product.price() * (100 - OFF_PERCENT) / 100 / 10 * 10;
            case DISCOUNT_END -> price = product.price();
        }
        if (price != null) {
            events.add(Event.price(product.id(), price));
        }
        return new Sent(questions, price, kind.rest.toSeconds());
    }

    synchronized List<Event> waiting(long broadcastId) {
        return List.copyOf(waiting.getOrDefault(broadcastId, List.of()));
    }

    /** 진행자가 받은 것만 지운다. 못 받았으면 다음 차례에 다시 알린다. */
    synchronized void told(long broadcastId, int count) {
        List<Event> events = waiting.get(broadcastId);
        if (events != null) {
            events.subList(0, count).clear();
        }
    }

    synchronized void forget(long broadcastId) {
        waiting.remove(broadcastId);
        pressed.remove(broadcastId);
    }
}
