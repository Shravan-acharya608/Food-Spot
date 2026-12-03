package com.foodspot.model;

public class OrderStatusHistory {
    private String id;
    private OrderStatus oldStatus;
    private OrderStatus newStatus;
    private String changedBy;
    private String reason;
    private long timestamp;

    public OrderStatusHistory() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public OrderStatus getOldStatus() { return oldStatus; }
    public void setOldStatus(OrderStatus oldStatus) { this.oldStatus = oldStatus; }
    public OrderStatus getNewStatus() { return newStatus; }
    public void setNewStatus(OrderStatus newStatus) { this.newStatus = newStatus; }
    public String getChangedBy() { return changedBy; }
    public void setChangedBy(String changedBy) { this.changedBy = changedBy; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
