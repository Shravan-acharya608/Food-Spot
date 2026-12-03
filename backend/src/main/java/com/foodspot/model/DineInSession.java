package com.foodspot.model;

public class DineInSession {
    private String id;
    private String restaurantId;
    private String tableId;
    private String tableNumber;
    private String qrToken;
    private String sessionStatus = "ACTIVE"; // ACTIVE, BILL_REQUESTED, CLOSED, EXPIRED
    private boolean billRequested = false;
    private long openedAt;
    private long expiresAt;
    private long closedAt;

    public DineInSession() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getTableId() { return tableId; }
    public void setTableId(String tableId) { this.tableId = tableId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public String getQrToken() { return qrToken; }
    public void setQrToken(String qrToken) { this.qrToken = qrToken; }
    public String getSessionStatus() { return sessionStatus; }
    public void setSessionStatus(String sessionStatus) { this.sessionStatus = sessionStatus; }
    public boolean isBillRequested() { return billRequested; }
    public void setBillRequested(boolean billRequested) { this.billRequested = billRequested; }
    public long getOpenedAt() { return openedAt; }
    public void setOpenedAt(long openedAt) { this.openedAt = openedAt; }
    public long getExpiresAt() { return expiresAt; }
    public void setExpiresAt(long expiresAt) { this.expiresAt = expiresAt; }
    public long getClosedAt() { return closedAt; }
    public void setClosedAt(long closedAt) { this.closedAt = closedAt; }
}
