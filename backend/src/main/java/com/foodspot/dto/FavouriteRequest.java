package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class FavouriteRequest {
    @NotBlank
    private String restaurantId;
    private String menuItemId;

    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getMenuItemId() { return menuItemId; }
    public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
}
