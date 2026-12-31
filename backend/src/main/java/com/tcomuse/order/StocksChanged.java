package com.tcomuse.order;

import java.util.List;
import java.util.Set;

/**
 * 이 옵션들의 재고가 바뀌었다. {@code broadcastIds}는 끝났어도 알릴 방송이다. 사거나 취소했으면 그 주문이 들어온 방송, 기업이 바꿨으면 그때 팔고 있던
 * 방송이고, 비어 있을 수 있다.
 */
record StocksChanged(Set<Long> broadcastIds, List<Long> optionIds) {}
