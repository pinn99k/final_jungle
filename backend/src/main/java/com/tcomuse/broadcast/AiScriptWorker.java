package com.tcomuse.broadcast;

import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.product.ProductSheet;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;

/** 맡긴 방송마다 AI에게 물어볼 것과 대본을 쓰게 한다(#322). AI가 답하지 않으면 다시 시키고, 그래도 안 되면 {@link BasicScript}를 준다. */
@Component
@ConditionalOnProperty(name = "app.ai-broadcast.write-scripts", matchIfMissing = true)
class AiScriptWorker {

    /** 임시. 실패할 때마다 이만큼 쉬고 다시 시킨다. 다 쓰고도 실패하면 기본 대본을 준다. */
    static final List<Duration> WAITS = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2));

    /** 일하던 서버가 꺼지면 이 시간 뒤에 다시 한다. 답을 기다리는 시간보다 길어야 같은 일을 둘이 하지 않는다. */
    private static final Duration LEASE = AiWriter.WRITE_TIMEOUT.plusMinutes(1);

    private static final Logger log = LoggerFactory.getLogger(AiScriptWorker.class);

    private final AiBroadcastStore store;
    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final ProductCatalogQuery catalog;
    private final AiTrendQuery trends;
    private final AiWriter writer;

    AiScriptWorker(
            AiBroadcastStore store,
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            ProductCatalogQuery catalog,
            AiTrendQuery trends,
            AiWriter writer) {
        this.store = store;
        this.broadcasts = broadcasts;
        this.products = products;
        this.catalog = catalog;
        this.trends = trends;
        this.writer = writer;
    }

    /** 대본 하나에 몇 분이 걸릴 수 있어 둘을 나란히 돌린다. */
    @Scheduled(fixedDelay = 3_000, scheduler = "aiScriptScheduler")
    @Scheduled(fixedDelay = 3_000, scheduler = "aiScriptScheduler")
    void workOnce() {
        Instant now = Instant.now();
        store.claim(now, now.plus(LEASE)).ifPresent(this::work);
    }

    private void work(AiBroadcast ai) {
        long id = ai.broadcastId();
        Optional<Broadcast> broadcast = broadcasts.findById(id);
        if (broadcast.isEmpty()) {
            // 집은 사이에 기업이 취소했다. 대본을 쓰는 동안 취소하면 답을 적을 줄이 없어 버려진다.
            return;
        }
        AiMaterial material = read(ai, broadcast.get().getTitle());
        if (ai.questions() == null) {
            orBasic(ai, () -> writer.ask(material), () -> BasicScript.questions(material))
                    .ifPresent(questions -> store.ask(id, questions, Instant.now()));
        } else {
            orBasic(ai, () -> writer.write(material), () -> BasicScript.write(material))
                    .ifPresent(script -> store.write(id, script));
        }
    }

    /** AI의 답. 마지막까지 실패했으면 기본으로 준비한 것이고, 다시 시키기로 했으면 비어 있다. */
    private <T> Optional<T> orBasic(AiBroadcast ai, Supplier<T> byAi, Supplier<T> basic) {
        if (!writer.isOn()) {
            return Optional.of(basic.get());
        }
        try {
            return Optional.of(byAi.get());
        } catch (HttpServerErrorException.ServiceUnavailable e) {
            // 대본을 쓸 모델을 고르지 않은 ai-engine이다. 다시 불러도 같아서 기다리지 않는다.
            log.warn("대본을 쓸 모델이 없음: broadcastId={}, step={}", ai.broadcastId(), ai.step());
            return Optional.of(basic.get());
        } catch (RuntimeException e) {
            int failed = ai.failedTries() + 1;
            log.warn(
                    "AI가 방송을 준비하지 못함: broadcastId={}, step={}, {}번째",
                    ai.broadcastId(),
                    ai.step(),
                    failed,
                    e);
            if (failed > WAITS.size()) {
                return Optional.of(basic.get());
            }
            store.retryAt(ai.broadcastId(), failed, Instant.now().plus(WAITS.get(failed - 1)));
            return Optional.empty();
        }
    }

    private AiMaterial read(AiBroadcast ai, String title) {
        long id = ai.broadcastId();
        List<ProductSheet> sheets =
                products.findAll(id).stream()
                        .map(product -> catalog.findSheet(product.id()))
                        .toList();
        return new AiMaterial(
                title,
                products.findCompanyNickname(id),
                sheets,
                trends.find(sheets.stream().map(ProductSheet::id).toList(), Instant.now()),
                ai.questions() == null ? List.of() : ai.questions());
    }
}
