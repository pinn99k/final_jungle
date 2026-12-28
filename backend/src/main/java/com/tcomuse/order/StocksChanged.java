package com.tcomuse.order;

import java.util.List;
import java.util.Set;

/** 사거나 취소해서 이 옵션들의 재고가 바뀌었다. {@code broadcastIds}는 그 주문이 들어온 방송이고, 비어 있을 수 있다. */
record StocksChanged(Set<Long> broadcastIds, List<Long> optionIds) {}
