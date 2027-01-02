package com.tcomuse.cart;

import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.broadcast.Broadcast;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 살 것을 모아 두고(R-812), 산 것은 뺀다. 재고는 잡아 두지 않는다. */
@Service
public class CartService {

    /** 한 번에 주문할 수 있는 가짓수와 같다. 임시. */
    private static final int MAX_ITEMS = 20;

    private final CartStore store;

    private final ActiveMembers activeMembers;

    CartService(CartStore store, ActiveMembers activeMembers) {
        this.store = store;
        this.activeMembers = activeMembers;
    }

    CartResponse get(long buyerId) {
        return new CartResponse(
                store.find(buyerId, Broadcast.ordersOpenIfEndedSince(Instant.now())));
    }

    @Transactional
    CartResponse add(long buyerId, CartRequest.Add request) {
        activeMembers.requireActive(buyerId);
        boolean alreadyIn = store.contains(buyerId, request.optionId());
        if (!store.add(buyerId, request.optionId(), request.broadcastId(), request.quantity())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다.");
        }
        CartResponse cart = get(buyerId);
        // 결제하지 않은 주문이 돌아오면 끝을 넘을 수 있다(putBack). 그때도 이미 담은 것은 다시 담을 수 있다.
        if (!alreadyIn && cart.items().size() > MAX_ITEMS) {
            throw new BusinessException(ErrorCode.CART_FULL);
        }
        return cart;
    }

    @Transactional
    CartResponse change(long buyerId, long optionId, int quantity) {
        activeMembers.requireActive(buyerId);
        if (!store.change(buyerId, optionId, quantity)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "장바구니에 없는 상품입니다.");
        }
        return get(buyerId);
    }

    @Transactional
    CartResponse remove(long buyerId, long optionId) {
        store.remove(buyerId, optionId);
        return get(buyerId);
    }

    /** 담긴 것을 살 때 주문의 트랜잭션 안에서 부른다. 담긴 것이 본 것과 다르면 주문도 되돌려진다. 창 두 개에서 같은 장바구니를 주문해도 한 번만 사진다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void take(long buyerId, long optionId, int quantity) {
        if (!store.take(buyerId, optionId, quantity)) {
            throw new BusinessException(ErrorCode.CART_CHANGED);
        }
    }

    /** 결제하지 않고 끝난 주문의 상품을 다시 담는다. 담을 수 있는 가짓수를 넘어도 잃지 않게 모두 담는다. 재고를 돌려놓는 트랜잭션 안에서 부른다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void putBack(long buyerId, long optionId, Long broadcastId, int quantity) {
        store.putBack(buyerId, optionId, broadcastId, quantity);
    }
}
