package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class CouponValidateRequest {
    @NotBlank
    private String restaurantId;
    @NotBlank
    private String code;
    private double subtotal;

    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public double getSubtotal() { return subtotal; }
    public void setSubtotal(double subtotal) { this.subtotal = subtotal; }
}
