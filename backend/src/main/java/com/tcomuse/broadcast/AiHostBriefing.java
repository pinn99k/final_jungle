package com.tcomuse.broadcast;

import com.tcomuse.broadcast.AiHostEngine.Answered;
import com.tcomuse.broadcast.AiHostEngine.Option;
import com.tcomuse.broadcast.AiHostEngine.Prepare;
import com.tcomuse.broadcast.AiHostEngine.Product;
import com.tcomuse.broadcast.AiHostEngine.Story;
import com.tcomuse.product.ProductCatalogQuery;
import com.tcomuse.product.ProductSheet;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** 진행자에게 줄 방송의 재료를 모은다. 승인한 대본에, 방송할 때의 가격과 재고를 붙인다. */
@Component
class AiHostBriefing {

    /** 진행자의 AI가 읽는 때. "저녁이네요" 같은 말의 근거가 된다. */
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("yyyy-MM-dd EEEE HH:mm '(방송 시작)'", Locale.KOREAN)
                    .withZone(ZoneId.of("Asia/Seoul"));

    private final AiBroadcastStore store;
    private final BroadcastRepository broadcasts;
    private final BroadcastProductStore products;
    private final ProductCatalogQuery catalog;

    AiHostBriefing(
            AiBroadcastStore store,
            BroadcastRepository broadcasts,
            BroadcastProductStore products,
            ProductCatalogQuery catalog) {
        this.store = store;
        this.broadcasts = broadcasts;
        this.products = products;
        this.catalog = catalog;
    }

    Prepare write(long broadcastId, List<BroadcastProduct> onSale, Duration left) {
        AiBroadcast ai = store.find(broadcastId).orElseThrow();
        Broadcast broadcast = broadcasts.findById(broadcastId).orElseThrow();
        AiScript script = ai.script();
        Instant startsAt =
                broadcast.getStartedAt() == null ? ai.startsAt() : broadcast.getStartedAt();
        return new Prepare(
                broadcast.getTitle(),
                products.participants(broadcastId).companyNickname(),
                WHEN.format(startsAt),
                left.toSeconds() / 60.0,
                onSale.stream().map(this::describe).toList(),
                ai.questions().stream()
                        .map(each -> new Answered(each.productId(), each.question(), each.answer()))
                        .toList(),
                script.analysis().order(),
                script.analysis().worries(),
                script.stories().stream()
                        .filter(story -> !story.removed())
                        .map(story ->
                                new Story(
                                        story.id(),
                                        story.productId(),
                                        story.topic(),
                                        story.must(),
                                        story.facts(),
                                        story.when(),
                                        story.examples(),
                                        story.event()))
                        .toList(),
                broadcast.isTrial());
    }

    private Product describe(BroadcastProduct product) {
        ProductSheet sheet = catalog.findSheet(product.id());
        return new Product(
                sheet.id(),
                sheet.name(),
                sheet.kind(),
                product.price(),
                sheet.description(),
                options(product),
                sheet.features(),
                sheet.notices());
    }

    static List<Option> options(BroadcastProduct product) {
        return product.options().stream()
                .map(each -> new Option(each.color(), each.size(), each.stock()))
                .toList();
    }
}
