package com.foodspot.model;

public class QrCodeRecord {
    private String token;
    private String type; // RESTAURANT or TABLE
    private String restaurantId;
    private String restaurantSlug;
    private String tableId;
    private String tableNumber;
    private String targetUrl;
    private boolean active = true;
    private long scanCount = 0;
    private long createdAt;
    private long updatedAt;

    public QrCodeRecord() {}

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getRestaurantSlug() { return restaurantSlug; }
    public void setRestaurantSlug(String restaurantSlug) { this.restaurantSlug = restaurantSlug; }
    public String getTableId() { return tableId; }
    public void setTableId(String tableId) { this.tableId = tableId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public String getTargetUrl() { return targetUrl; }
    public void setTargetUrl(String targetUrl) { this.targetUrl = targetUrl; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public long getScanCount() { return scanCount; }
    public void setScanCount(long scanCount) { this.scanCount = scanCount; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
