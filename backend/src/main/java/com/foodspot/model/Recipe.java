package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class Recipe {
    private String id;
    private String restaurantId;
    private String menuItemId;
    private String menuItemName;
    private List<RecipeIngredient> ingredients = new ArrayList<>();
    private long updatedAt;

    public static class RecipeIngredient {
        private String ingredientId;
        private String ingredientName;
        private String unit;
        private double quantityPerUnit;

        public String getIngredientId() { return ingredientId; }
        public void setIngredientId(String ingredientId) { this.ingredientId = ingredientId; }
        public String getIngredientName() { return ingredientName; }
        public void setIngredientName(String ingredientName) { this.ingredientName = ingredientName; }
        public String getUnit() { return unit; }
        public void setUnit(String unit) { this.unit = unit; }
        public double getQuantityPerUnit() { return quantityPerUnit; }
        public void setQuantityPerUnit(double quantityPerUnit) { this.quantityPerUnit = quantityPerUnit; }
    }

    public Recipe() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getMenuItemId() { return menuItemId; }
    public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
    public String getMenuItemName() { return menuItemName; }
    public void setMenuItemName(String menuItemName) { this.menuItemName = menuItemName; }
    public List<RecipeIngredient> getIngredients() { return ingredients; }
    public void setIngredients(List<RecipeIngredient> ingredients) { this.ingredients = ingredients != null ? ingredients : new ArrayList<>(); }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
