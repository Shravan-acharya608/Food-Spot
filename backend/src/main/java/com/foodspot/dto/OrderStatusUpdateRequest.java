package com.foodspot.dto;

import com.foodspot.model.OrderStatus;
import jakarta.validation.constraints.NotNull;

public class OrderStatusUpdateRequest {
    @NotNull
    private OrderStatus status;
    private String reason;
    private Integer estimatedPreparationTimeMinutes;
    private Integer delayMinutes;
    private String kitchenDelayNote;
    private String unavailableIngredientNote;

    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Integer getEstimatedPreparationTimeMinutes() { return estimatedPreparationTimeMinutes; }
    public void setEstimatedPreparationTimeMinutes(Integer estimatedPreparationTimeMinutes) { this.estimatedPreparationTimeMinutes = estimatedPreparationTimeMinutes; }
    public Integer getDelayMinutes() { return delayMinutes; }
    public void setDelayMinutes(Integer delayMinutes) { this.delayMinutes = delayMinutes; }
    public String getKitchenDelayNote() { return kitchenDelayNote; }
    public void setKitchenDelayNote(String kitchenDelayNote) { this.kitchenDelayNote = kitchenDelayNote; }
    public String getUnavailableIngredientNote() { return unavailableIngredientNote; }
    public void setUnavailableIngredientNote(String unavailableIngredientNote) { this.unavailableIngredientNote = unavailableIngredientNote; }
}
