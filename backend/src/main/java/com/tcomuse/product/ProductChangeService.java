package com.tcomuse.product;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.product.ProductChangeStore.Values;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 올린 상품의 가격과 재고를 바꾼다(R-822). 이름, 사진, 상품 정보는 올린 뒤에 고칠 수 없다(결정 #380). */
@Service
class ProductChangeService {

    private final ProductChangeStore changes;
    private final ApplicationEventPublisher events;

    ProductChangeService(ProductChangeStore changes, ApplicationEventPublisher events) {
        this.changes = changes;
        this.events = events;
    }

    /** 남의 상품도 없는 상품과 똑같이 답한다. */
    MyProductDetailResponse find(long companyId, long productId) {
        return changes.find(companyId, productId, now())
                .orElseThrow(ProductChangeService::notFound);
    }

    /** 가격, 재고, 바꾼 기록은 모두 저장되거나 하나도 저장되지 않는다. */
    @Transactional
    MyProductDetailResponse change(
            long companyId, long productId, UUID requestId, ProductChangeRequest request) {
        ProductChangeRequest asked = request.onlyChanged();
        if (asked.price() == null && asked.stocks().isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "바꿀 것이 없습니다.");
        }
        // 같은 상품을 바꾸는 요청은 여기서 한 줄로 선다. 같은 요청이 겹쳐 와도 나중 것은 앞의 것이 남긴 기록을 본다.
        int price =
                changes.lockPrice(companyId, productId).orElseThrow(ProductChangeService::notFound);
        Optional<Boolean> earlier = changes.findSame(productId, requestId, asked);
        if (earlier.isPresent()) {
            if (!earlier.get()) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return find(companyId, productId);
        }

        Instant now = now();
        Integer newPrice = asked.price() == null ? null : asked.price().to();
        if (newPrice != null) {
            changePrice(productId, price, asked.price(), now);
        }
        // 재고를 잠그면 그 옵션을 사는 사람이 트랜잭션이 끝날 때까지 기다린다. 잠기는 시간을 줄이려고 가격 다음에 한다.
        Map<Long, Integer> stocks = Map.of();
        Map<Long, Integer> newStocks = Map.of();
        if (!asked.stocks().isEmpty()) {
            stocks = changes.lockStocks(productId, optionIds(asked));
            newStocks = changeStocks(stocks, asked.stocks());
        }
        changes.record(
                productId,
                companyId,
                requestId,
                asked,
                new Values(newPrice == null ? null : price, stocks),
                new Values(newPrice, newStocks),
                now);
        if (!newStocks.isEmpty()) {
            events.publishEvent(
                    new ProductStocksChanged(
                            List.copyOf(newStocks.keySet()),
                            changes.findSellingBroadcasts(productId, now)));
        }
        return find(companyId, productId);
    }

    private void changePrice(
            long productId, int price, ProductChangeRequest.Price asked, Instant now) {
        changes.waitForStartingBroadcasts(productId);
        if (!changes.findSellingBroadcasts(productId, now).isEmpty()) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "방송에서 팔고 있는 상품은 가격을 바꿀 수 없습니다. 방송이 끝나고 5분 뒤에 바꿔 주세요.");
        }
        if (price != asked.from()) {
            throw new BusinessException(ErrorCode.PRICE_CHANGED);
        }
        changes.updatePrice(productId, asked.to());
    }

    /**
     * 적은 값을 그대로 넣지 않고 기업이 늘리거나 줄인 만큼만 바꾼다. 10개를 보고 15개로 고치는 사이 3개가 팔렸으면 12개다. 15개로 두면 이미 판 3개를 또 팔게
     * 된다. 0은 그만 팔겠다는 뜻이라 그사이 늘었어도 0으로 만든다.
     */
    private Map<Long, Integer> changeStocks(
            Map<Long, Integer> stocks, List<ProductChangeRequest.Stock> asked) {
        if (stocks.size() != asked.size()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "이 상품에 없는 옵션입니다.");
        }
        Map<Long, Integer> changed = new TreeMap<>();
        for (ProductChangeRequest.Stock stock : asked) {
            int now = stocks.get(stock.optionId());
            int moved =
                    stock.to() == 0
                            ? 0
                            : Math.clamp(
                                    (long) now + stock.to() - stock.from(),
                                    0,
                                    ProductOption.MAX_STOCK);
            changed.put(stock.optionId(), moved);
        }
        changes.updateStocks(changed);
        return changed;
    }

    private static List<Long> optionIds(ProductChangeRequest asked) {
        List<Long> ids =
                asked.stocks().stream()
                        .map(ProductChangeRequest.Stock::optionId)
                        .distinct()
                        .toList();
        if (ids.size() != asked.stocks().size()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "같은 옵션은 한 번만 담을 수 있습니다.");
        }
        return ids;
    }

    /** 주문을 받는 5분과 가격을 잠그는 5분이 같은 순간에 끝나게, 주문처럼 밀리초까지만 센다. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "없는 상품입니다.");
    }
}
