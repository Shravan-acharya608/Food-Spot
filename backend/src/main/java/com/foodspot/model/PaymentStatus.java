package com.foodspot.model;

public enum PaymentStatus {
    PENDING,
    INITIATED,
    PENDING_VERIFICATION,
    UNPAID_ON_ARRIVAL,
    SUCCESS,
    FAILED,
    REFUND_PENDING,
    REFUNDED,
    PARTIALLY_REFUNDED
}
