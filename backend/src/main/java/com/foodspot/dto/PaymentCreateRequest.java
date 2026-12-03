package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class PaymentCreateRequest {
    @NotBlank
    private String orderId;
    private String idempotencyKey;

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}
