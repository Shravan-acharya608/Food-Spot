package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class CartItem {
    private String id;
    private String menuItemId;
    private String menuItemName;
    private String imageUrl;
    private int quantity;
    private List<String> selectedCustomizationIds = new ArrayList<>();
    private List<String> selectedAddOnIds = new ArrayList<>();
    private String spiceLevel;
    private String instructions;
    private double computedUnitPrice;
    private double computedLineTotal;

    public CartItem() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getMenuItemId() { return menuItemId; }
    public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
    public String getMenuItemName() { return menuItemName; }
    public void setMenuItemName(String menuItemName) { this.menuItemName = menuItemName; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public List<String> getSelectedCustomizationIds() { return selectedCustomizationIds; }
    public void setSelectedCustomizationIds(List<String> selectedCustomizationIds) { this.selectedCustomizationIds = selectedCustomizationIds != null ? selectedCustomizationIds : new ArrayList<>(); }
    public List<String> getSelectedAddOnIds() { return selectedAddOnIds; }
    public void setSelectedAddOnIds(List<String> selectedAddOnIds) { this.selectedAddOnIds = selectedAddOnIds != null ? selectedAddOnIds : new ArrayList<>(); }
    public String getSpiceLevel() { return spiceLevel; }
    public void setSpiceLevel(String spiceLevel) { this.spiceLevel = spiceLevel; }
    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }
    public double getComputedUnitPrice() { return computedUnitPrice; }
    public void setComputedUnitPrice(double computedUnitPrice) { this.computedUnitPrice = computedUnitPrice; }
    public double getComputedLineTotal() { return computedLineTotal; }
    public void setComputedLineTotal(double computedLineTotal) { this.computedLineTotal = computedLineTotal; }
}
