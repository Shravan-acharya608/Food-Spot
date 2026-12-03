package com.foodspot.model;

public class InventoryTransaction {
    private String id;
    private String restaurantId;
    private String ingredientId;
    private String ingredientName;
    private InventoryTransactionType transactionType;
    private double quantityDelta;
    private double stockAfter;
    private String referenceOrderId;
    private String note;
    private String createdBy;
    private long createdAt;

    public InventoryTransaction() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getIngredientId() { return ingredientId; }
    public void setIngredientId(String ingredientId) { this.ingredientId = ingredientId; }
    public String getIngredientName() { return ingredientName; }
    public void setIngredientName(String ingredientName) { this.ingredientName = ingredientName; }
    public InventoryTransactionType getTransactionType() { return transactionType; }
    public void setTransactionType(InventoryTransactionType transactionType) { this.transactionType = transactionType; }
    public double getQuantityDelta() { return quantityDelta; }
    public void setQuantityDelta(double quantityDelta) { this.quantityDelta = quantityDelta; }
    public double getStockAfter() { return stockAfter; }
    public void setStockAfter(double stockAfter) { this.stockAfter = stockAfter; }
    public String getReferenceOrderId() { return referenceOrderId; }
    public void setReferenceOrderId(String referenceOrderId) { this.referenceOrderId = referenceOrderId; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
}
