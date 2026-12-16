package com.foodspot.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public class OrderScheduleAdjustRequest {
    @Min(1)
    @Max(300)
    private Integer estimatedPreparationTimeMinutes;
    @Min(0)
    @Max(180)
    private Integer delayMinutes;
    private String kitchenDelayNote;
    private Boolean markDelayed;

    public Integer getEstimatedPreparationTimeMinutes() { return estimatedPreparationTimeMinutes; }
    public void setEstimatedPreparationTimeMinutes(Integer estimatedPreparationTimeMinutes) { this.estimatedPreparationTimeMinutes = estimatedPreparationTimeMinutes; }
    public Integer getDelayMinutes() { return delayMinutes; }
    public void setDelayMinutes(Integer delayMinutes) { this.delayMinutes = delayMinutes; }
    public String getKitchenDelayNote() { return kitchenDelayNote; }
    public void setKitchenDelayNote(String kitchenDelayNote) { this.kitchenDelayNote = kitchenDelayNote; }
    public Boolean getMarkDelayed() { return markDelayed; }
    public void setMarkDelayed(Boolean markDelayed) { this.markDelayed = markDelayed; }
}
