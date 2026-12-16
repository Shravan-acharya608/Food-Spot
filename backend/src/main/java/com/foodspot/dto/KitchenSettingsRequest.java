package com.foodspot.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public class KitchenSettingsRequest {
    @Min(1)
    @Max(20)
    private Integer kitchenConcurrentCapacity;
    @Min(0)
    @Max(120)
    private Integer kitchenBusyExtraMinutes;

    public Integer getKitchenConcurrentCapacity() { return kitchenConcurrentCapacity; }
    public void setKitchenConcurrentCapacity(Integer kitchenConcurrentCapacity) { this.kitchenConcurrentCapacity = kitchenConcurrentCapacity; }
    public Integer getKitchenBusyExtraMinutes() { return kitchenBusyExtraMinutes; }
    public void setKitchenBusyExtraMinutes(Integer kitchenBusyExtraMinutes) { this.kitchenBusyExtraMinutes = kitchenBusyExtraMinutes; }
}
