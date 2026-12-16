package com.foodspot.model;

public class PaymentRecord {
    private String id;
    private String orderId;
    private String customerUid;
    private String restaurantId;
    private String gateway; // RAZORPAY, DEMO_SANDBOX
    private String paymentChannel;
    private String upiTransactionRef;
    private String gatewayOrderId;
    private String gatewayReference;
    private String paymentUrl;
    private double amount;
    private String currency = "INR";
    private PaymentStatus status = PaymentStatus.PENDING;
    private boolean demoTransaction;
    private String idempotencyKey;
    private String failureReason;
    private String settledToAccountId;
    private double ownerShareAmount;
    private double platformCommissionAmount;
    private long createdAt;
    private long updatedAt;

    public PaymentRecord() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getCustomerUid() { return customerUid; }
    public void setCustomerUid(String customerUid) { this.customerUid = customerUid; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getGateway() { return gateway; }
    public void setGateway(String gateway) { this.gateway = gateway; }
    public String getPaymentChannel() { return paymentChannel; }
    public void setPaymentChannel(String paymentChannel) { this.paymentChannel = paymentChannel; }
    public String getUpiTransactionRef() { return upiTransactionRef; }
    public void setUpiTransactionRef(String upiTransactionRef) { this.upiTransactionRef = upiTransactionRef; }
    public String getGatewayOrderId() { return gatewayOrderId; }
    public void setGatewayOrderId(String gatewayOrderId) { this.gatewayOrderId = gatewayOrderId; }
    public String getGatewayReference() { return gatewayReference; }
    public void setGatewayReference(String gatewayReference) { this.gatewayReference = gatewayReference; }
    public String getPaymentUrl() { return paymentUrl; }
    public void setPaymentUrl(String paymentUrl) { this.paymentUrl = paymentUrl; }
    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public PaymentStatus getStatus() { return status; }
    public void setStatus(PaymentStatus status) { this.status = status; }
    public boolean isDemoTransaction() { return demoTransaction; }
    public void setDemoTransaction(boolean demoTransaction) { this.demoTransaction = demoTransaction; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public String getSettledToAccountId() { return settledToAccountId; }
    public void setSettledToAccountId(String settledToAccountId) { this.settledToAccountId = settledToAccountId; }
    public double getOwnerShareAmount() { return ownerShareAmount; }
    public void setOwnerShareAmount(double ownerShareAmount) { this.ownerShareAmount = ownerShareAmount; }
    public double getPlatformCommissionAmount() { return platformCommissionAmount; }
    public void setPlatformCommissionAmount(double platformCommissionAmount) { this.platformCommissionAmount = platformCommissionAmount; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
