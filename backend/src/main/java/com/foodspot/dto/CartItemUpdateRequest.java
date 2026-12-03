package com.foodspot.dto;

import jakarta.validation.constraints.Min;
import java.util.List;

public class CartItemUpdateRequest {
    @Min(1)
    private int quantity = 1;
    private List<String> selectedCustomizationIds;
    private List<String> selectedAddOnIds;
    private String spiceLevel;
    private String instructions;

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public List<String> getSelectedCustomizationIds() { return selectedCustomizationIds; }
    public void setSelectedCustomizationIds(List<String> selectedCustomizationIds) { this.selectedCustomizationIds = selectedCustomizationIds; }
    public List<String> getSelectedAddOnIds() { return selectedAddOnIds; }
    public void setSelectedAddOnIds(List<String> selectedAddOnIds) { this.selectedAddOnIds = selectedAddOnIds; }
    public String getSpiceLevel() { return spiceLevel; }
    public void setSpiceLevel(String spiceLevel) { this.spiceLevel = spiceLevel; }
    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }
}
