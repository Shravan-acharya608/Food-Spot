package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class Cart {
    private String uid;
    private String restaurantId;
    private String restaurantName;
    private List<CartItem> items = new ArrayList<>();
    private long updatedAt;

    public Cart() {}

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getRestaurantName() { return restaurantName; }
    public void setRestaurantName(String restaurantName) { this.restaurantName = restaurantName; }
    public List<CartItem> getItems() { return items; }
    public void setItems(List<CartItem> items) { this.items = items != null ? items : new ArrayList<>(); }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
