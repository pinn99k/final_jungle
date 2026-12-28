package com.tcomuse.order;

import java.util.List;

/** 사거나 취소해서 이 옵션들의 재고가 바뀌었다. 방송과 상관없는 주문이면 {@code broadcastId}가 비어 있다. */
record StocksChanged(Long broadcastId, List<Long> optionIds) {}
