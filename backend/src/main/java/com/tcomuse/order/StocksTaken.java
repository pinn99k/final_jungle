package com.tcomuse.order;

import java.util.List;

/** 이 옵션들의 재고를 줄였다. 방송과 상관없이 산 주문이면 {@code broadcastId}가 비어 있다. */
record StocksTaken(Long broadcastId, List<Long> optionIds) {}
