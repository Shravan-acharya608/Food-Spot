package com.foodspot.dto;

import com.foodspot.model.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.ArrayList;
import java.util.List;

public class GuestTableOrderRequest {
    @NotEmpty
    @Valid
    private List<ItemLine> items = new ArrayList<>();
    private PaymentMethod paymentMethod = PaymentMethod.ONLINE_RAZORPAY;
    private String paymentChannel;
    private String guestName;
    private String guestPhone;
    private String instructions;
    private String idempotencyKey;

    public static class ItemLine {
        @NotBlank
        private String menuItemId;
        @Min(1)
        private int quantity = 1;
        private List<String> selectedCustomizationIds = new ArrayList<>();
        private List<String> selectedAddOnIds = new ArrayList<>();
        private String spiceLevel;
        private String instructions;

        public String getMenuItemId() { return menuItemId; }
        public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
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
    }

    public List<ItemLine> getItems() { return items; }
    public void setItems(List<ItemLine> items) { this.items = items != null ? items : new ArrayList<>(); }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getPaymentChannel() { return paymentChannel; }
    public void setPaymentChannel(String paymentChannel) { this.paymentChannel = paymentChannel; }
    public String getGuestName() { return guestName; }
    public void setGuestName(String guestName) { this.guestName = guestName; }
    public String getGuestPhone() { return guestPhone; }
    public void setGuestPhone(String guestPhone) { this.guestPhone = guestPhone; }
    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}
