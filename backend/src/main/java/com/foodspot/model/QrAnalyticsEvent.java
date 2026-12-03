package com.foodspot.model;

public class QrAnalyticsEvent {
    private String id;
    private String restaurantId;
    private String tableId;
    private String qrToken;
    private String eventType; // RESTAURANT_QR_SCAN, TABLE_QR_SCAN, PAGE_VISIT, QR_ORDER_CREATED, QR_ORDER_COMPLETED
    private OrderSource source;
    private String relatedOrderId;
    private long timestamp;

    public QrAnalyticsEvent() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getTableId() { return tableId; }
    public void setTableId(String tableId) { this.tableId = tableId; }
    public String getQrToken() { return qrToken; }
    public void setQrToken(String qrToken) { this.qrToken = qrToken; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public OrderSource getSource() { return source; }
    public void setSource(OrderSource source) { this.source = source; }
    public String getRelatedOrderId() { return relatedOrderId; }
    public void setRelatedOrderId(String relatedOrderId) { this.relatedOrderId = relatedOrderId; }
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
