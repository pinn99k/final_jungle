package com.tcomuse.broadcast;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.auth.Role;
import com.tcomuse.auth.TestAccounts;
import com.tcomuse.broadcast.AiTrial.End;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;

/**
 * 시험 시나리오(R-1005). 한 번 누르면 진짜 AI가 대본을 쓰고, 그 대본으로 바로 방송을 켠다. 사람이 승인하지 않은 말이 나가므로 켠 사람만 본다. 대본은
 * {@link AiScriptWorker}가, 방송은 {@link AiHostRunner}가 맡긴 방송과 같은 길로 한다.
 */
@Service
class AiTrialService {

    /** 켤 수 없는 까닭. */
    enum Blocked {
        /** 시험을 켜지 않은 서버다. */
        OFF,
        /** ai-engine이 답하지 않는다. */
        ENGINE,
        /** 대본을 쓸 AI를 고르지 않았다. */
        WRITER,
        KEY,
        MODEL,
        /** 하루에 쓸 돈을 정하지 않았다. */
        CAP,
        VOICE,
        /** 오늘 쓸 돈이 한 번 시험할 만큼 남지 않았다. */
        MONEY,
        /** 시험할 상품이 없다. */
        PRODUCT
    }

    /**
     * @param leftMs 방송이 끝날 때까지 남은 시간. 켜기 전과 끝난 뒤에는 {@code null}이다
     */
    record Mine(long id, Long broadcastId, AiTrial.Step step, Long leftMs, End endReason) {}

    /**
     * @param blocked 켤 수 있으면 {@code null}이다
     * @param spentUsd 오늘 쓴 돈. 알 수 없으면 {@code null}이다
     * @param busyMinutes 다른 사람이 시험하고 있으면 늦어도 몇 분 뒤에 끝나는지. 누구인지는 알리지 않는다
     * @param trial 내가 마지막으로 한 시험
     */
    record View(
            Blocked blocked,
            Double spentUsd,
            Double limitUsd,
            boolean fakeVoice,
            List<AiTrialStore.Choice> products,
            Long busyMinutes,
            Mine trial) {}

    /** 임시. 5분에 셋을 넘기면 하나를 제대로 소개하지 못하고, 대본도 길어져 돈이 더 든다. */
    static final int MAX_PRODUCTS = 3;

    private static final int CHOICES = 12;

    /** 끝난 까닭을 이만큼만 보여 준다. */
    private static final Duration RECENT = Duration.ofMinutes(10);

    private static final Logger log = LoggerFactory.getLogger(AiTrialService.class);

    private final AiTrialStore trials;
    private final AiBroadcastStore store;
    private final BroadcastRepository broadcasts;
    private final BookingStore booking;
    private final BroadcastProductStore products;
    private final BroadcastEnder ender;
    private final AiHostEngine engine;
    private final AiWriter writer;
    private final AiTestEventService tests;
    private final AiTrialStock stock;
    private final AiTrialGate gate;
    private final TestAccounts accounts;
    private final TransactionTemplate transaction;
    private final boolean on;

    AiTrialService(
            AiTrialStore trials,
            AiBroadcastStore store,
            BroadcastRepository broadcasts,
            BookingStore booking,
            BroadcastProductStore products,
            BroadcastEnder ender,
            AiHostEngine engine,
            AiWriter writer,
            AiTestEventService tests,
            AiTrialStock stock,
            AiTrialGate gate,
            TestAccounts accounts,
            TransactionTemplate transaction,
            @Value("${app.ai-broadcast.trial}") boolean on) {
        this.trials = trials;
        this.store = store;
        this.broadcasts = broadcasts;
        this.booking = booking;
        this.products = products;
        this.ender = ender;
        this.engine = engine;
        this.writer = writer;
        this.tests = tests;
        this.stock = stock;
        this.gate = gate;
        this.accounts = accounts;
        this.transaction = transaction;
        this.on = on;
    }

    /** 시험은 운영자와 미리 만든 시험용 기업만 한다. 누구나 기업으로 가입할 수 있어 역할만 보면 안 된다. */
    boolean allows(CurrentMember me) {
        return me.role() == Role.ADMIN
                || me.role() == Role.COMPANY && accounts.companyEmails().contains(me.email());
    }

    View view(CurrentMember me) {
        requireAllowed(me);
        Instant now = Instant.now();
        Optional<AiTrial> open = trials.findOpen();
        Long busyMinutes =
                open.filter(trial -> trial.starterId() != me.id())
                        .map(trial -> minutesUntil(trial.endsBy(), now))
                        .orElse(null);
        Mine mine =
                trials.findLast(me.id())
                        .filter(trial ->
                                trial.endedAt() == null
                                        || trial.endedAt().isAfter(now.minus(RECENT)))
                        .map(trial -> mine(trial, now))
                        .orElse(null);
        List<AiTrialStore.Choice> choices =
                company(me).map(id -> trials.findChoices(id, CHOICES)).orElse(List.of());
        Optional<AiHostEngine.Ready> ready = ready();
        Blocked blocked = blocked(ready);
        return new View(
                blocked == null && choices.isEmpty() ? Blocked.PRODUCT : blocked,
                ready.map(AiHostEngine.Ready::spentUsd).orElse(null),
                ready.map(AiHostEngine.Ready::limitUsd).orElse(null),
                ready.map(AiHostEngine.Ready::fakeVoice).orElse(false),
                choices,
                busyMinutes,
                mine);
    }

    void start(CurrentMember me, List<Long> productIds) {
        requireAllowed(me);
        if (productIds.isEmpty()
                || productIds.size() > MAX_PRODUCTS
                || new HashSet<>(productIds).size() != productIds.size()) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR, "상품은 1개부터 %d개까지 고릅니다.".formatted(MAX_PRODUCTS));
        }
        if (blocked(ready()) != null) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "지금은 시험 방송을 켤 수 없습니다.");
        }
        long companyId =
                company(me)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다."));
        transaction.executeWithoutResult(status -> add(me.id(), companyId, productIds));
        gate.remember(trials.findOpen());
    }

    private void add(long starterId, long companyId, List<Long> productIds) {
        booking.lockHost(companyId, companyId);
        if (!booking.lockProducts(companyId, productIds)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Broadcast broadcast =
                broadcasts.saveAndFlush(
                        Broadcast.trial(
                                trials.findChoices(companyId, Integer.MAX_VALUE).stream()
                                        .filter(each -> each.id() == productIds.getFirst())
                                        .map(AiTrialStore.Choice::name)
                                        .findFirst()
                                        .orElse("오늘의 상품"),
                                companyId,
                                now));
        long id = broadcast.getId();
        booking.addProducts(id, productIds);
        store.add(id, companyId, UUID.randomUUID(), now, now);
        if (!trials.add(id, starterId, now)) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "다른 시험이 아직 끝나지 않았습니다.");
        }
    }

    /** 이미 끝났으면 그대로 둔다. */
    void stop(CurrentMember me, long id) {
        mineOpen(me, id).ifPresent(trial -> finish(trial, End.STOPPED));
    }

    AiTestEventService.Sent send(
            CurrentMember me, long id, AiTestEventService.Kind kind, Long productId, Instant now) {
        return tests.send(live(me, id), kind, productId, now);
    }

    /** 이 방송 안에서만 재고를 줄인다. {@code stocks}가 비어 있으면 모두 되돌린다. */
    void change(CurrentMember me, long id, List<AiTrialStock.Stock> stocks) {
        long broadcastId = live(me, id).getId();
        List<BroadcastProduct> real = products.findAll(broadcastId);
        Map<Long, Integer> most = new HashMap<>();
        real.forEach(product ->
                product.options().forEach(option -> most.put(option.id(), option.stock())));
        for (AiTrialStock.Stock each : stocks) {
            Integer left = most.get(each.optionId());
            if (left == null || each.stock() < 0 || each.stock() > left) {
                throw new BusinessException(
                        ErrorCode.VALIDATION_ERROR, "재고는 진짜 재고 안에서만 줄일 수 있습니다.");
            }
        }
        stock.change(broadcastId, stocks, real);
    }

    /** AI가 안 되어 끝낸다. 돈이 모자라서인지는 ai-engine에 물어 가린다. */
    void fail(long broadcastId, End reason) {
        trials.findOpen()
                .filter(trial -> Long.valueOf(broadcastId).equals(trial.broadcastId()))
                .ifPresent(trial ->
                        finish(trial, blocked(ready()) == Blocked.MONEY ? End.MONEY : reason));
    }

    /** 진행자가 마지막 인사까지 마쳤다. */
    void done(long broadcastId) {
        trials.findOpen()
                .filter(trial -> Long.valueOf(broadcastId).equals(trial.broadcastId()))
                .ifPresent(trial -> finish(trial, End.DONE));
    }

    void hear(long broadcastId, Instant at) {
        trials.hear(broadcastId, at);
    }

    /** 화면을 닫아도, 진행자가 답하지 않아도 정한 때에 끝낸다. */
    void keep(Instant now) {
        Optional<AiTrial> open = trials.findOpen();
        gate.remember(open);
        open.ifPresent(trial -> {
            End over = trial.over(now);
            if (over != null) {
                finish(trial, over);
            }
        });
    }

    /** 대본을 쓰는 일의 이름. 번호만 적으면 DB를 새로 만든 PC에서 전에 그만둔 일과 겹친다. */
    static String job(long broadcastId, Instant createdAt) {
        return broadcastId + "-" + createdAt.toEpochMilli();
    }

    private void finish(AiTrial trial, End reason) {
        Long broadcastId = trial.broadcastId();
        Boolean ended =
                transaction.execute(status -> {
                    if (!trials.end(trial.id(), reason, Instant.now())) {
                        return false;
                    }
                    broadcasts
                            .findWithLockById(broadcastId)
                            .ifPresent(broadcast -> {
                                if (broadcast.getStatus() == BroadcastStatus.SCHEDULED) {
                                    store.remove(broadcastId);
                                } else {
                                    ender.end(broadcast, EndReason.HOST);
                                }
                            });
                    return true;
                });
        if (!Boolean.TRUE.equals(ended)) {
            return;
        }
        log.info("시험 방송을 끝냄: broadcastId={}, 까닭={}", broadcastId, reason);
        stock.forget(broadcastId);
        if (trial.step() == AiTrial.Step.WRITING) {
            try {
                writer.giveUp(job(broadcastId, trial.createdAt()));
            } catch (RestClientException e) {
                log.warn("쓰던 대본을 그만두게 하지 못함: broadcastId={}", broadcastId);
            }
        }
    }

    private Optional<AiTrial> mineOpen(CurrentMember me, long id) {
        requireAllowed(me);
        AiTrial last =
                trials.findLast(me.id())
                        .filter(trial -> trial.id() == id)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "시험을 찾을 수 없습니다."));
        return Optional.of(last).filter(trial -> trial.endedAt() == null);
    }

    private Broadcast live(CurrentMember me, long id) {
        return mineOpen(me, id)
                .filter(trial -> trial.step() == AiTrial.Step.LIVE)
                .flatMap(trial -> broadcasts.findById(trial.broadcastId()))
                .orElseThrow(() ->
                        new BusinessException(
                                ErrorCode.INVALID_STATE, "AI 진행자가 방송하는 동안에만 시험할 수 있습니다."));
    }

    private void requireAllowed(CurrentMember me) {
        if (!allows(me)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /** 기업은 자기 상품으로, 운영자는 팔 것이 있는 시험용 기업의 상품으로 한다. */
    private Optional<Long> company(CurrentMember me) {
        return me.role() == Role.COMPANY
                ? Optional.of(me.id())
                : trials.findCompany(accounts.companyEmails());
    }

    private Optional<AiHostEngine.Ready> ready() {
        if (!on || !engine.isOn()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(engine.ready());
        } catch (RestClientException e) {
            log.warn("ai-engine에 시험할 수 있는지 묻지 못함: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Blocked blocked(Optional<AiHostEngine.Ready> ready) {
        if (!on) {
            return Blocked.OFF;
        }
        if (ready.isEmpty()) {
            return Blocked.ENGINE;
        }
        return ready.get().missing().stream()
                .findFirst()
                .map(each -> Blocked.valueOf(each.toUpperCase(Locale.ROOT)))
                .orElse(null);
    }

    private static Mine mine(AiTrial trial, Instant now) {
        Long left =
                trial.step() == AiTrial.Step.LIVE
                        ? Math.clamp(
                                Duration.between(now, trial.endsBy()).toMillis(),
                                0,
                                AiTrial.LENGTH.toMillis())
                        : null;
        return new Mine(trial.id(), trial.broadcastId(), trial.step(), left, trial.endReason());
    }

    private static long minutesUntil(Instant end, Instant now) {
        return Math.max(1, Math.ceilDiv(Duration.between(now, end).toSeconds(), 60));
    }
}
