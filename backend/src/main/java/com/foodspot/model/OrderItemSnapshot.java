package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class OrderItemSnapshot {
    private String menuItemId;
    private String itemName;
    private String foodType;
    private int quantity;
    private double baseUnitPrice;
    private double effectiveUnitPrice;
    private double lineTotal;
    private List<String> customizationsSummary = new ArrayList<>();
    private List<String> addOnsSummary = new ArrayList<>();
    private String spiceLevel;
    private String instructions;
    private int preparationTimeMinutes = 15;

    public OrderItemSnapshot() {}

    public String getMenuItemId() { return menuItemId; }
    public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public String getFoodType() { return foodType; }
    public void setFoodType(String foodType) { this.foodType = foodType; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public double getBaseUnitPrice() { return baseUnitPrice; }
    public void setBaseUnitPrice(double baseUnitPrice) { this.baseUnitPrice = baseUnitPrice; }
    public double getEffectiveUnitPrice() { return effectiveUnitPrice; }
    public void setEffectiveUnitPrice(double effectiveUnitPrice) { this.effectiveUnitPrice = effectiveUnitPrice; }
    public double getLineTotal() { return lineTotal; }
    public void setLineTotal(double lineTotal) { this.lineTotal = lineTotal; }
    public List<String> getCustomizationsSummary() { return customizationsSummary; }
    public void setCustomizationsSummary(List<String> customizationsSummary) { this.customizationsSummary = customizationsSummary != null ? customizationsSummary : new ArrayList<>(); }
    public List<String> getAddOnsSummary() { return addOnsSummary; }
    public void setAddOnsSummary(List<String> addOnsSummary) { this.addOnsSummary = addOnsSummary != null ? addOnsSummary : new ArrayList<>(); }
    public String getSpiceLevel() { return spiceLevel; }
    public void setSpiceLevel(String spiceLevel) { this.spiceLevel = spiceLevel; }
    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }
    public int getPreparationTimeMinutes() { return preparationTimeMinutes; }
    public void setPreparationTimeMinutes(int preparationTimeMinutes) { this.preparationTimeMinutes = preparationTimeMinutes; }
}
