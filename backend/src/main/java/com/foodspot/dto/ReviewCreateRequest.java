package com.foodspot.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public class ReviewCreateRequest {
    @NotBlank
    private String orderId;
    @Min(1) @Max(5)
    private int restaurantRating;
    @Min(1) @Max(5)
    private int foodRating;
    @NotBlank
    private String reviewText;

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public int getRestaurantRating() { return restaurantRating; }
    public void setRestaurantRating(int restaurantRating) { this.restaurantRating = restaurantRating; }
    public int getFoodRating() { return foodRating; }
    public void setFoodRating(int foodRating) { this.foodRating = foodRating; }
    public String getReviewText() { return reviewText; }
    public void setReviewText(String reviewText) { this.reviewText = reviewText; }
}
