package com.foodspot.dto;

import com.foodspot.model.FoodType;
import com.foodspot.model.MenuItem;
import com.foodspot.model.MenuItemAvailability;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public class MenuItemRequest {
    @NotBlank
    private String categoryId;
    @NotBlank
    private String name;
    private String description;
    private String imageUrl;
    private String videoUrl;
    @DecimalMin("0.01")
    private double price;
    @NotNull
    private FoodType foodType = FoodType.VEG;
    @Min(0)
    private int preparationTimeMinutes = 15;
    @NotNull
    private MenuItemAvailability availability = MenuItemAvailability.AVAILABLE;
    private List<MenuItem.CustomizationGroup> customizationGroups;
    private List<MenuItem.AddOnItem> addOns;
    private List<String> spiceLevels;
    private String allergenInformation;
    private boolean popular;

    public String getCategoryId() { return categoryId; }
    public void setCategoryId(String categoryId) { this.categoryId = categoryId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public String getVideoUrl() { return videoUrl; }
    public void setVideoUrl(String videoUrl) { this.videoUrl = videoUrl; }
    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }
    public FoodType getFoodType() { return foodType; }
    public void setFoodType(FoodType foodType) { this.foodType = foodType; }
    public int getPreparationTimeMinutes() { return preparationTimeMinutes; }
    public void setPreparationTimeMinutes(int preparationTimeMinutes) { this.preparationTimeMinutes = preparationTimeMinutes; }
    public MenuItemAvailability getAvailability() { return availability; }
    public void setAvailability(MenuItemAvailability availability) { this.availability = availability; }
    public List<MenuItem.CustomizationGroup> getCustomizationGroups() { return customizationGroups; }
    public void setCustomizationGroups(List<MenuItem.CustomizationGroup> customizationGroups) { this.customizationGroups = customizationGroups; }
    public List<MenuItem.AddOnItem> getAddOns() { return addOns; }
    public void setAddOns(List<MenuItem.AddOnItem> addOns) { this.addOns = addOns; }
    public List<String> getSpiceLevels() { return spiceLevels; }
    public void setSpiceLevels(List<String> spiceLevels) { this.spiceLevels = spiceLevels; }
    public String getAllergenInformation() { return allergenInformation; }
    public void setAllergenInformation(String allergenInformation) { this.allergenInformation = allergenInformation; }
    public boolean isPopular() { return popular; }
    public void setPopular(boolean popular) { this.popular = popular; }
}
