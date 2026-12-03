package com.foodspot.dto;

import com.foodspot.model.Recipe;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public class RecipeRequest {
    @NotBlank
    private String restaurantId;
    @NotBlank
    private String menuItemId;
    @NotEmpty
    private List<Recipe.RecipeIngredient> ingredients;

    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getMenuItemId() { return menuItemId; }
    public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
    public List<Recipe.RecipeIngredient> getIngredients() { return ingredients; }
    public void setIngredients(List<Recipe.RecipeIngredient> ingredients) { this.ingredients = ingredients; }
}
