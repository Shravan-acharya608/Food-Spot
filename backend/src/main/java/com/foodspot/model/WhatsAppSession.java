package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class WhatsAppSession {
    private String phoneNumber;
    private String customerUid;
    private String selectedRestaurantId;
    private String selectedRestaurantName;
    private String pendingIntent;
    private List<DraftOrderItem> draftItems = new ArrayList<>();
    private String draftOrderType;
    private String draftTableNumber;
    private String draftArrivalTime;
    private String lastOrderId;
    private long updatedAt;

    public static class DraftOrderItem {
        private String menuItemId;
        private String itemName;
        private int quantity;
        private double unitPrice;

        public DraftOrderItem() {}

        public String getMenuItemId() { return menuItemId; }
        public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
        public String getItemName() { return itemName; }
        public void setItemName(String itemName) { this.itemName = itemName; }
        public int getQuantity() { return quantity; }
        public void setQuantity(int quantity) { this.quantity = quantity; }
        public double getUnitPrice() { return unitPrice; }
        public void setUnitPrice(double unitPrice) { this.unitPrice = unitPrice; }
    }

    public WhatsAppSession() {}

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getCustomerUid() { return customerUid; }
    public void setCustomerUid(String customerUid) { this.customerUid = customerUid; }
    public String getSelectedRestaurantId() { return selectedRestaurantId; }
    public void setSelectedRestaurantId(String selectedRestaurantId) { this.selectedRestaurantId = selectedRestaurantId; }
    public String getSelectedRestaurantName() { return selectedRestaurantName; }
    public void setSelectedRestaurantName(String selectedRestaurantName) { this.selectedRestaurantName = selectedRestaurantName; }
    public String getPendingIntent() { return pendingIntent; }
    public void setPendingIntent(String pendingIntent) { this.pendingIntent = pendingIntent; }
    public List<DraftOrderItem> getDraftItems() { return draftItems; }
    public void setDraftItems(List<DraftOrderItem> draftItems) { this.draftItems = draftItems != null ? draftItems : new ArrayList<>(); }
    public String getDraftOrderType() { return draftOrderType; }
    public void setDraftOrderType(String draftOrderType) { this.draftOrderType = draftOrderType; }
    public String getDraftTableNumber() { return draftTableNumber; }
    public void setDraftTableNumber(String draftTableNumber) { this.draftTableNumber = draftTableNumber; }
    public String getDraftArrivalTime() { return draftArrivalTime; }
    public void setDraftArrivalTime(String draftArrivalTime) { this.draftArrivalTime = draftArrivalTime; }
    public String getLastOrderId() { return lastOrderId; }
    public void setLastOrderId(String lastOrderId) { this.lastOrderId = lastOrderId; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
