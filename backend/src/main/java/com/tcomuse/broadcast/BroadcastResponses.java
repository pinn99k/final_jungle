package com.tcomuse.broadcast;

import com.tcomuse.broadcast.BroadcastEventStore.CurrentProduct;
import com.tcomuse.broadcast.BroadcastQuery.LiveRow;
import com.tcomuse.broadcast.BroadcastQuery.OptionRow;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

/** {@code docs/api.md} 4장의 답. */
final class BroadcastResponses {

    private BroadcastResponses() {}

    record ShownProduct(String name, String imageUrl, int price) {}

    record LiveItem(
            long id, String title, String hostNickname, Instant startedAt, ShownProduct product) {

        static LiveItem from(LiveRow row) {
            ShownProduct product =
                    row.productName() == null
                            ? null
                            : new ShownProduct(
                                    row.productName(), row.productImageUrl(), row.productPrice());
            return new LiveItem(
                    row.id(), row.title(), row.hostNickname(), row.startedAt(), product);
        }
    }

    record Option(long id, String color, String size, int stock) {}

    record Product(long id, String name, String imageUrl, int price, List<Option> options) {

        /** 옵션마다 한 줄인 결과를 상품마다 묶는다. 소개할 순서는 그대로 둔다. */
        static List<Product> from(List<OptionRow> rows) {
            return rows.stream()
                    .collect(
                            Collectors.groupingBy(
                                    OptionRow::productId, LinkedHashMap::new, Collectors.toList()))
                    .values()
                    .stream()
                    .map(Product::ofOne)
                    .toList();
        }

        private static Product ofOne(List<OptionRow> rows) {
            OptionRow first = rows.getFirst();
            return new Product(
                    first.productId(),
                    first.name(),
                    first.imageUrl(),
                    first.price(),
                    rows.stream()
                            .map(r -> new Option(r.optionId(), r.color(), r.size(), r.stock()))
                            .toList());
        }
    }

    record Detail(
            long id,
            String title,
            BroadcastStatus status,
            String hostNickname,
            Instant startedAt,
            Instant endedAt,
            EndReason endReason,
            CurrentProduct current,
            List<Product> products) {}

    record Started(BroadcastStatus status, Instant startedAt) {}

    record Ended(BroadcastStatus status, Instant endedAt, EndReason endReason) {}

    record EndNotice(Instant endedAt, EndReason endReason) {}

    record Report(long visitorCount, long orderCount, long salesAmount, EndReason endReason) {}
}
