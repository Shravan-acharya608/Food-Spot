package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class PaymentVerifyRequest {
    @NotBlank
    private String paymentId;
    private String gatewayOrderId;
    private String gatewayPaymentId;
    private String gatewaySignature;
    private String upiTransactionRef;
    private String paymentApp;
    private Boolean demoSuccess;

    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public String getGatewayOrderId() { return gatewayOrderId; }
    public void setGatewayOrderId(String gatewayOrderId) { this.gatewayOrderId = gatewayOrderId; }
    public String getGatewayPaymentId() { return gatewayPaymentId; }
    public void setGatewayPaymentId(String gatewayPaymentId) { this.gatewayPaymentId = gatewayPaymentId; }
    public String getGatewaySignature() { return gatewaySignature; }
    public void setGatewaySignature(String gatewaySignature) { this.gatewaySignature = gatewaySignature; }
    public String getUpiTransactionRef() { return upiTransactionRef; }
    public void setUpiTransactionRef(String upiTransactionRef) { this.upiTransactionRef = upiTransactionRef; }
    public String getPaymentApp() { return paymentApp; }
    public void setPaymentApp(String paymentApp) { this.paymentApp = paymentApp; }
    public Boolean getDemoSuccess() { return demoSuccess; }
    public void setDemoSuccess(Boolean demoSuccess) { this.demoSuccess = demoSuccess; }
}
