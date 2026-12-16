package com.foodspot.model;

public class KitchenAnnouncement {
    private String id;
    private String restaurantId;
    private String orderId;
    private String orderNumber;
    private String tableReference;
    private String type; // NEW_ORDER, PREP_START_DUE, CUSTOMER_ARRIVED, ORDER_DELAYED, ORDER_UPDATED, ORDER_CANCELLED, PAYMENT_CONFIRMED
    private String message;
    private String dedupeKey;
    private java.util.List<String> coveredOrderKeys = new java.util.ArrayList<>();
    private boolean acknowledged = false;
    private String acknowledgedBy;
    private long acknowledgedAt;
    private long scheduledForAt;
    private long createdAt;

    public KitchenAnnouncement() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public String getTableReference() { return tableReference; }
    public void setTableReference(String tableReference) { this.tableReference = tableReference; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getDedupeKey() { return dedupeKey; }
    public void setDedupeKey(String dedupeKey) { this.dedupeKey = dedupeKey; }
    public java.util.List<String> getCoveredOrderKeys() { return coveredOrderKeys; }
    public void setCoveredOrderKeys(java.util.List<String> coveredOrderKeys) { this.coveredOrderKeys = coveredOrderKeys != null ? coveredOrderKeys : new java.util.ArrayList<>(); }
    public boolean isAcknowledged() { return acknowledged; }
    public void setAcknowledged(boolean acknowledged) { this.acknowledged = acknowledged; }
    public String getAcknowledgedBy() { return acknowledgedBy; }
    public void setAcknowledgedBy(String acknowledgedBy) { this.acknowledgedBy = acknowledgedBy; }
    public long getAcknowledgedAt() { return acknowledgedAt; }
    public void setAcknowledgedAt(long acknowledgedAt) { this.acknowledgedAt = acknowledgedAt; }
    public long getScheduledForAt() { return scheduledForAt; }
    public void setScheduledForAt(long scheduledForAt) { this.scheduledForAt = scheduledForAt; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
}
