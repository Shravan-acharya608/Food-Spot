package com.foodspot.dto;

import com.foodspot.model.Restaurant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;

public class RestaurantRequest {
    @NotBlank
    private String name;
    private String slug;
    @NotBlank
    private String description;
    private String logoUrl;
    private String coverImageUrl;
    @NotEmpty
    private List<String> cuisineTypes;
    private Restaurant.RestaurantAddress address;
    private Restaurant.RestaurantContact contact;
    private Map<String, Restaurant.OpeningHoursWindow> openingHours;
    private List<String> weeklyHolidays;
    private List<String> specialHolidayDates;
    private Restaurant.DeliverySettings deliverySettings;
    private Restaurant.OrderingOptions orderingOptions;
    private Boolean temporarilyClosed;
    private Boolean vegOnly;
    private String priceTier;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }
    public String getCoverImageUrl() { return coverImageUrl; }
    public void setCoverImageUrl(String coverImageUrl) { this.coverImageUrl = coverImageUrl; }
    public List<String> getCuisineTypes() { return cuisineTypes; }
    public void setCuisineTypes(List<String> cuisineTypes) { this.cuisineTypes = cuisineTypes; }
    public Restaurant.RestaurantAddress getAddress() { return address; }
    public void setAddress(Restaurant.RestaurantAddress address) { this.address = address; }
    public Restaurant.RestaurantContact getContact() { return contact; }
    public void setContact(Restaurant.RestaurantContact contact) { this.contact = contact; }
    public Map<String, Restaurant.OpeningHoursWindow> getOpeningHours() { return openingHours; }
    public void setOpeningHours(Map<String, Restaurant.OpeningHoursWindow> openingHours) { this.openingHours = openingHours; }
    public List<String> getWeeklyHolidays() { return weeklyHolidays; }
    public void setWeeklyHolidays(List<String> weeklyHolidays) { this.weeklyHolidays = weeklyHolidays; }
    public List<String> getSpecialHolidayDates() { return specialHolidayDates; }
    public void setSpecialHolidayDates(List<String> specialHolidayDates) { this.specialHolidayDates = specialHolidayDates; }
    public Restaurant.DeliverySettings getDeliverySettings() { return deliverySettings; }
    public void setDeliverySettings(Restaurant.DeliverySettings deliverySettings) { this.deliverySettings = deliverySettings; }
    public Restaurant.OrderingOptions getOrderingOptions() { return orderingOptions; }
    public void setOrderingOptions(Restaurant.OrderingOptions orderingOptions) { this.orderingOptions = orderingOptions; }
    public Boolean getTemporarilyClosed() { return temporarilyClosed; }
    public void setTemporarilyClosed(Boolean temporarilyClosed) { this.temporarilyClosed = temporarilyClosed; }
    public Boolean getVegOnly() { return vegOnly; }
    public void setVegOnly(Boolean vegOnly) { this.vegOnly = vegOnly; }
    public String getPriceTier() { return priceTier; }
    public void setPriceTier(String priceTier) { this.priceTier = priceTier; }
}
