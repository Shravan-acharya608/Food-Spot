package com.foodspot.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum OrderStatus {
    PLACED,
    CONFIRMED,
    REJECTED,
    PREPARING,
    READY_FOR_PICKUP,
    READY_FOR_DELIVERY,
    PICKED_UP,
    OUT_FOR_DELIVERY,
    DELIVERED,
    COMPLETED,
    CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(PLACED, EnumSet.of(CONFIRMED, REJECTED, CANCELLED)),
            Map.entry(CONFIRMED, EnumSet.of(PREPARING, CANCELLED, REJECTED)),
            Map.entry(PREPARING, EnumSet.of(READY_FOR_PICKUP, READY_FOR_DELIVERY, COMPLETED)),
            Map.entry(READY_FOR_PICKUP, EnumSet.of(PICKED_UP, COMPLETED)),
            Map.entry(READY_FOR_DELIVERY, EnumSet.of(PICKED_UP, OUT_FOR_DELIVERY)),
            Map.entry(PICKED_UP, EnumSet.of(OUT_FOR_DELIVERY, DELIVERED, COMPLETED)),
            Map.entry(OUT_FOR_DELIVERY, EnumSet.of(DELIVERED, COMPLETED)),
            Map.entry(DELIVERED, EnumSet.of(COMPLETED)),
            Map.entry(COMPLETED, EnumSet.noneOf(OrderStatus.class)),
            Map.entry(REJECTED, EnumSet.noneOf(OrderStatus.class)),
            Map.entry(CANCELLED, EnumSet.noneOf(OrderStatus.class))
    );

    public boolean canTransitionTo(OrderStatus next) {
        return ALLOWED_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(OrderStatus.class)).contains(next);
    }

    public boolean isCancellableByCustomer() {
        return this == PLACED || this == CONFIRMED;
    }
}
