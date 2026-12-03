package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class SupportTicketCreateRequest {
    private String restaurantId;
    private String orderId;
    @NotBlank
    private String category;
    @NotBlank
    private String subject;
    @NotBlank
    private String description;

    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
