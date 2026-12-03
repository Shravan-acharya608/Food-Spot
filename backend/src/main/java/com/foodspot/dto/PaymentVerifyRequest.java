package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class PaymentVerifyRequest {
    @NotBlank
    private String paymentId;
    private String gatewayOrderId;
    private String gatewayPaymentId;
    private String gatewaySignature;
    private Boolean demoSuccess;

    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public String getGatewayOrderId() { return gatewayOrderId; }
    public void setGatewayOrderId(String gatewayOrderId) { this.gatewayOrderId = gatewayOrderId; }
    public String getGatewayPaymentId() { return gatewayPaymentId; }
    public void setGatewayPaymentId(String gatewayPaymentId) { this.gatewayPaymentId = gatewayPaymentId; }
    public String getGatewaySignature() { return gatewaySignature; }
    public void setGatewaySignature(String gatewaySignature) { this.gatewaySignature = gatewaySignature; }
    public Boolean getDemoSuccess() { return demoSuccess; }
    public void setDemoSuccess(Boolean demoSuccess) { this.demoSuccess = demoSuccess; }
}
