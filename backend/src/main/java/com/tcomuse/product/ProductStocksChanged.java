package com.tcomuse.product;

import java.util.List;

/** 기업이 이 옵션들의 재고를 바꿨다. {@code broadcastIds}는 그때 이 상품을 팔고 있던 방송이다. 끝난 지 5분이 안 된 방송도 들어 있다. */
public record ProductStocksChanged(List<Long> optionIds, List<Long> broadcastIds) {}
