package com.foodspot.dto;

import com.foodspot.model.InventoryTransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class InventoryTransactionRequest {
    @NotBlank
    private String restaurantId;
    @NotBlank
    private String ingredientId;
    @NotNull
    private InventoryTransactionType transactionType;
    private double quantityDelta;
    private String note;

    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getIngredientId() { return ingredientId; }
    public void setIngredientId(String ingredientId) { this.ingredientId = ingredientId; }
    public InventoryTransactionType getTransactionType() { return transactionType; }
    public void setTransactionType(InventoryTransactionType transactionType) { this.transactionType = transactionType; }
    public double getQuantityDelta() { return quantityDelta; }
    public void setQuantityDelta(double quantityDelta) { this.quantityDelta = quantityDelta; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
