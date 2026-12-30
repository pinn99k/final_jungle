package com.tcomuse.product;

import java.util.List;

/** 기업이 이 옵션들의 재고를 바꿨다. */
public record ProductStocksChanged(List<Long> optionIds) {}
