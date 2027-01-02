package com.tcomuse.wish;

import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 상품을 찜하고 모아 본다(R-828). 찜한 시점의 가격을 남겨 인하 여부를 보여 준다. */
@Service
class WishService {

    /** 한 사람이 찜할 수 있는 최대 상품 수. 임시. */
    static final int MAX_WISHES = 500;

    private final WishStore store;
    private final ActiveMembers activeMembers;

    WishService(WishStore store, ActiveMembers activeMembers) {
        this.store = store;
        this.activeMembers = activeMembers;
    }

    WishIdsResponse ids(long memberId) {
        return new WishIdsResponse(store.findProductIds(memberId));
    }

    WishListResponse list(long memberId) {
        return new WishListResponse(store.findAll(memberId));
    }

    @Transactional
    void add(long memberId, long productId) {
        // FOR NO KEY UPDATE를 먼저 잡아야 동시 찜 요청끼리 FOR SHARE -> FOR NO KEY UPDATE 승격 교착이 생기지 않는다.
        store.lockMember(memberId);
        activeMembers.requireActive(memberId);
        int currentPrice =
                store.findProductPrice(productId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없습니다."));
        // 이미 찜한 상품이면 500개가 꽉 찬 상태에서도 200이고, 처음 찜한 가격과 시각을 유지한다.
        if (store.exists(memberId, productId)) {
            return;
        }
        if (store.countByMember(memberId) >= MAX_WISHES) {
            throw new BusinessException(ErrorCode.WISH_LIMIT_EXCEEDED);
        }
        store.insert(memberId, productId, currentPrice, Instant.now());
    }

    @Transactional
    void remove(long memberId, long productId) {
        store.delete(memberId, productId);
    }
}
