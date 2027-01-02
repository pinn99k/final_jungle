package com.tcomuse.order;

import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.order.SellerOrder.Status;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class SellerOrderService {
    private static final int PAGE_SIZE = 30;
    private final SellerOrderStore store;

    SellerOrderService(SellerOrderStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    SellerOrder.Page list(long companyId, Status status, long before) {
        List<SellerOrder> page = store.list(companyId, status, before, PAGE_SIZE + 1);
        if (page.size() <= PAGE_SIZE) {
            return new SellerOrder.Page(page, null);
        }
        return new SellerOrder.Page(page.subList(0, PAGE_SIZE), page.get(PAGE_SIZE - 1).id());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    SellerOrder detail(long companyId, long id) {
        return store.find(companyId, id).orElseThrow(SellerOrderService::missing);
    }

    @Transactional
    SellerOrder prepare(long companyId, long id) {
        SellerOrder order = lock(companyId, id);
        if (order.status() == Status.NEW) {
            store.prepare(companyId, id);
            return detail(companyId, id);
        }
        return order;
    }

    @Transactional
    SellerOrder ship(long companyId, long id, ShipmentRequest request) {
        SellerOrder order = lock(companyId, id);
        if (!request.matches(order)) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATE, "보낼 상품이 바뀌었습니다. 남은 수량을 다시 확인해 주세요.");
        }
        if (order.status() == Status.SHIPPED
                && request.carrier().equals(order.carrier())
                && request.trackingNumber().equals(order.trackingNumber())) {
            return order;
        }
        if (order.status() != Status.PREPARING) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "준비 중인 주문에만 송장을 등록할 수 있습니다.");
        }
        store.ship(companyId, id, request);
        return detail(companyId, id);
    }

    private SellerOrder lock(long companyId, long id) {
        if (!store.lock(companyId, id)) {
            throw missing();
        }
        // 잠금을 기다리는 동안 끝난 취소까지 보이도록 다음 SQL에서 수량을 읽는다.
        SellerOrder order = detail(companyId, id);
        if (order.status() == Status.CANCELED) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "모두 취소한 주문입니다.");
        }
        return order;
    }

    private static BusinessException missing() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
