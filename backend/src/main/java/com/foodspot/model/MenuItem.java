package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class MenuItem {
    private String id;
    private String restaurantId;
    private String categoryId;
    private String name;
    private String description;
    private String imageUrl;
    private String videoUrl;
    private double price;
    private FoodType foodType = FoodType.VEG;
    private int preparationTimeMinutes = 15;
    private MenuItemAvailability availability = MenuItemAvailability.AVAILABLE;
    private List<CustomizationGroup> customizationGroups = new ArrayList<>();
    private List<AddOnItem> addOns = new ArrayList<>();
    private List<String> spiceLevels = new ArrayList<>();
    private String allergenInformation;
    private boolean popular = false;
    private long createdAt;
    private long updatedAt;

    public static class CustomizationGroup {
        private String id;
        private String name;
        private boolean required;
        private boolean multiSelect;
        private List<CustomizationOption> options = new ArrayList<>();

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public boolean isRequired() { return required; }
        public void setRequired(boolean required) { this.required = required; }
        public boolean isMultiSelect() { return multiSelect; }
        public void setMultiSelect(boolean multiSelect) { this.multiSelect = multiSelect; }
        public List<CustomizationOption> getOptions() { return options; }
        public void setOptions(List<CustomizationOption> options) { this.options = options != null ? options : new ArrayList<>(); }
    }

    public static class CustomizationOption {
        private String id;
        private String name;
        private double priceDelta;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public double getPriceDelta() { return priceDelta; }
        public void setPriceDelta(double priceDelta) { this.priceDelta = priceDelta; }
    }

    public static class AddOnItem {
        private String id;
        private String name;
        private double price;
        private boolean available = true;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public double getPrice() { return price; }
        public void setPrice(double price) { this.price = price; }
        public boolean isAvailable() { return available; }
        public void setAvailable(boolean available) { this.available = available; }
    }

    public MenuItem() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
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
    public List<CustomizationGroup> getCustomizationGroups() { return customizationGroups; }
    public void setCustomizationGroups(List<CustomizationGroup> customizationGroups) { this.customizationGroups = customizationGroups != null ? customizationGroups : new ArrayList<>(); }
    public List<AddOnItem> getAddOns() { return addOns; }
    public void setAddOns(List<AddOnItem> addOns) { this.addOns = addOns != null ? addOns : new ArrayList<>(); }
    public List<String> getSpiceLevels() { return spiceLevels; }
    public void setSpiceLevels(List<String> spiceLevels) { this.spiceLevels = spiceLevels != null ? spiceLevels : new ArrayList<>(); }
    public String getAllergenInformation() { return allergenInformation; }
    public void setAllergenInformation(String allergenInformation) { this.allergenInformation = allergenInformation; }
    public boolean isPopular() { return popular; }
    public void setPopular(boolean popular) { this.popular = popular; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
