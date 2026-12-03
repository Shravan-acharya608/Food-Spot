package com.foodspot.model;

public class RestaurantTable {
    private String id;
    private String restaurantId;
    private String tableNumber;
    private int capacity;
    private String section;
    private TableStatus status = TableStatus.AVAILABLE;
    private String qrTokenReference;
    private boolean active = true;

    public RestaurantTable() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }
    public TableStatus getStatus() { return status; }
    public void setStatus(TableStatus status) { this.status = status; }
    public String getQrTokenReference() { return qrTokenReference; }
    public void setQrTokenReference(String qrTokenReference) { this.qrTokenReference = qrTokenReference; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
