package com.foodspot.model;

public class RefundRecord {
    private String id;
    private String paymentId;
    private String orderId;
    private String restaurantId;
    private double amount;
    private String reason;
    private String status; // REFUND_PENDING, REFUNDED, FAILED
    private String gatewayRefundReference;
    private String initiatedBy;
    private long createdAt;

    public RefundRecord() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getGatewayRefundReference() { return gatewayRefundReference; }
    public void setGatewayRefundReference(String gatewayRefundReference) { this.gatewayRefundReference = gatewayRefundReference; }
    public String getInitiatedBy() { return initiatedBy; }
    public void setInitiatedBy(String initiatedBy) { this.initiatedBy = initiatedBy; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
}
