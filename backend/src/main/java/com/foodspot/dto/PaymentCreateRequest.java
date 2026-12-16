package com.foodspot.dto;

import com.foodspot.model.PaymentMethod;
import jakarta.validation.constraints.NotBlank;

public class PaymentCreateRequest {
    @NotBlank
    private String orderId;
    private String idempotencyKey;
    private PaymentMethod paymentMethod;
    private String paymentChannel;

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getPaymentChannel() { return paymentChannel; }
    public void setPaymentChannel(String paymentChannel) { this.paymentChannel = paymentChannel; }
}
