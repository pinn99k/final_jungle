package com.tcomuse.order;

import java.time.Instant;

record OrderResponse(long orderId, int totalAmount, Instant orderedAt) {}
