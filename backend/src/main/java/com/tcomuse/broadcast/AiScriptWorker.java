package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiScript.Question;
import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.product.ProductFaqStore;
import com.tcomuse.product.ProductSheet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
    private final ProductFaqStore faqs;
    private final AiTrendQuery trends;
    private final AiWriter writer;
    private final AiTrialService trials;

    AiScriptWorker(
            AiBroadcastStore store,
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            ProductCatalogQuery catalog,
            ProductFaqStore faqs,
            AiTrendQuery trends,
            AiWriter writer,
            AiTrialService trials) {
        this.store = store;
        this.broadcasts = broadcasts;
        this.products = products;
        this.catalog = catalog;
        this.faqs = faqs;
        this.trends = trends;
        this.writer = writer;
        this.trials = trials;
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
        if (broadcast.get().isTrial()) {
            workTrial(ai, material);
        } else if (ai.questions() == null) {
            orBasic(ai, () -> writer.ask(material), () -> BasicScript.questions(material))
                    .ifPresent(asked -> store.ask(id, material.asking(asked), Instant.now()));
        } else {
            orBasic(ai, () -> writer.write(material, null), () -> BasicScript.write(material))
                    .ifPresent(script -> store.write(id, script));
        }
    }

    /** 시험 방송(R-1005). 묻지 않고 전에 적은 답만으로 쓰게 하고, 다 쓰면 바로 켠다. 진짜 AI를 보려는 것이라 기본 대본으로 대신하지 않는다. */
    private void workTrial(AiBroadcast ai, AiMaterial material) {
        long id = ai.broadcastId();
        if (ai.questions() == null) {
            List<Question> known = material.asking(List.of());
            store.ask(id, known, Instant.now());
            store.answer(id, known, Instant.now());
            return;
        }
        try {
            store.write(id, writer.write(material, AiTrialService.job(id, ai.createdAt())));
        } catch (RuntimeException e) {
            log.warn("AI가 시험 방송의 대본을 쓰지 못함: broadcastId={}", id, e);
            trials.fail(id, AiTrial.End.SCRIPT);
            return;
        }
        Instant now = Instant.now();
        store.approve(id, now, now);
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
        List<Long> productIds = sheets.stream().map(ProductSheet::id).toList();
        return new AiMaterial(
                title,
                products.participants(id).companyNickname(),
                sheets,
                trends.find(productIds, Instant.now()),
                ai.questions() == null ? answered(ai.companyId(), productIds) : ai.questions());
    }

    /** 기업이 전에 적은 답. 이 방송에 베껴 두므로, 나중에 답을 고쳐도 승인한 대본의 근거는 그대로다. */
    private List<Question> answered(long companyId, List<Long> productIds) {
        List<Question> answered = new ArrayList<>();
        for (ProductFaqStore.Faq faq : faqs.find(companyId, productIds)) {
            answered.add(
                    new Question(
                            "q" + (answered.size() + 1),
                            faq.productId(),
                            faq.question(),
                            faq.answer(),
                            faq.updatedAt()));
        }
        return answered;
    }
}
