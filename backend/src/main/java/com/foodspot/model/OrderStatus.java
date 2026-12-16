package com.foodspot.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum OrderStatus {
    AWAITING_PAYMENT("Awaiting Payment"),
    PLACED("Received"),
    SCHEDULED("Scheduled"),
    CONFIRMED("Confirmed"),
    REJECTED("Rejected"),
    PREPARING("Preparing"),
    DELAYED("Delayed"),
    READY("Ready"),
    READY_FOR_PICKUP("Ready"),
    READY_FOR_DELIVERY("Ready for Delivery"),
    SERVED("Served"),
    PICKED_UP("Picked Up"),
    OUT_FOR_DELIVERY("Out for Delivery"),
    DELIVERED("Delivered"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    private final String displayLabel;

    OrderStatus(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(AWAITING_PAYMENT, EnumSet.of(PLACED, SCHEDULED, CANCELLED)),
            Map.entry(PLACED, EnumSet.of(CONFIRMED, SCHEDULED, PREPARING, DELAYED, REJECTED, CANCELLED)),
            Map.entry(SCHEDULED, EnumSet.of(CONFIRMED, PREPARING, DELAYED, READY, READY_FOR_PICKUP, READY_FOR_DELIVERY, REJECTED, CANCELLED)),
            Map.entry(CONFIRMED, EnumSet.of(SCHEDULED, PREPARING, DELAYED, CANCELLED, REJECTED)),
            Map.entry(PREPARING, EnumSet.of(DELAYED, READY, READY_FOR_PICKUP, READY_FOR_DELIVERY, SERVED, COMPLETED, CANCELLED)),
            Map.entry(DELAYED, EnumSet.of(PREPARING, READY, READY_FOR_PICKUP, READY_FOR_DELIVERY, SERVED, COMPLETED, CANCELLED)),
            Map.entry(READY, EnumSet.of(SERVED, PICKED_UP, OUT_FOR_DELIVERY, DELIVERED, COMPLETED, DELAYED)),
            Map.entry(READY_FOR_PICKUP, EnumSet.of(SERVED, PICKED_UP, COMPLETED)),
            Map.entry(READY_FOR_DELIVERY, EnumSet.of(PICKED_UP, OUT_FOR_DELIVERY)),
            Map.entry(SERVED, EnumSet.of(COMPLETED)),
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
        return this == AWAITING_PAYMENT || this == PLACED || this == CONFIRMED || this == SCHEDULED;
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == REJECTED || this == CANCELLED;
    }
}
