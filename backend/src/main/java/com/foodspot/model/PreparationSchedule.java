package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class PreparationSchedule {
    private String id;
    private String orderId;
    private String orderNumber;
    private String restaurantId;
    private String tableReference;
    private boolean advanceOrder;
    private long expectedArrivalAt;
    private long scheduledPrepStartAt;
    private long estimatedReadyAt;
    private int totalEstimatedMinutes;
    private int baseMakespanMinutes;
    private int workloadDelayMinutes;
    private int cookAdjustmentMinutes;
    private int kitchenCapacityUsed;
    private String status = "SCHEDULED"; // SCHEDULED, ACTIVE, DELAYED, COMPLETED, CANCELLED
    private List<ScheduledDishTask> tasks = new ArrayList<>();
    private long createdAt;
    private long updatedAt;

    public static class ScheduledDishTask {
        private String menuItemId;
        private String itemName;
        private int quantity;
        private int unitPrepMinutes;
        private int stationIndex;
        private long plannedStartAt;
        private long plannedFinishAt;

        public ScheduledDishTask() {}

        public String getMenuItemId() { return menuItemId; }
        public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
        public String getItemName() { return itemName; }
        public void setItemName(String itemName) { this.itemName = itemName; }
        public int getQuantity() { return quantity; }
        public void setQuantity(int quantity) { this.quantity = quantity; }
        public int getUnitPrepMinutes() { return unitPrepMinutes; }
        public void setUnitPrepMinutes(int unitPrepMinutes) { this.unitPrepMinutes = unitPrepMinutes; }
        public int getStationIndex() { return stationIndex; }
        public void setStationIndex(int stationIndex) { this.stationIndex = stationIndex; }
        public long getPlannedStartAt() { return plannedStartAt; }
        public void setPlannedStartAt(long plannedStartAt) { this.plannedStartAt = plannedStartAt; }
        public long getPlannedFinishAt() { return plannedFinishAt; }
        public void setPlannedFinishAt(long plannedFinishAt) { this.plannedFinishAt = plannedFinishAt; }
    }

    public PreparationSchedule() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getTableReference() { return tableReference; }
    public void setTableReference(String tableReference) { this.tableReference = tableReference; }
    public boolean isAdvanceOrder() { return advanceOrder; }
    public void setAdvanceOrder(boolean advanceOrder) { this.advanceOrder = advanceOrder; }
    public long getExpectedArrivalAt() { return expectedArrivalAt; }
    public void setExpectedArrivalAt(long expectedArrivalAt) { this.expectedArrivalAt = expectedArrivalAt; }
    public long getScheduledPrepStartAt() { return scheduledPrepStartAt; }
    public void setScheduledPrepStartAt(long scheduledPrepStartAt) { this.scheduledPrepStartAt = scheduledPrepStartAt; }
    public long getEstimatedReadyAt() { return estimatedReadyAt; }
    public void setEstimatedReadyAt(long estimatedReadyAt) { this.estimatedReadyAt = estimatedReadyAt; }
    public int getTotalEstimatedMinutes() { return totalEstimatedMinutes; }
    public void setTotalEstimatedMinutes(int totalEstimatedMinutes) { this.totalEstimatedMinutes = totalEstimatedMinutes; }
    public int getBaseMakespanMinutes() { return baseMakespanMinutes; }
    public void setBaseMakespanMinutes(int baseMakespanMinutes) { this.baseMakespanMinutes = baseMakespanMinutes; }
    public int getWorkloadDelayMinutes() { return workloadDelayMinutes; }
    public void setWorkloadDelayMinutes(int workloadDelayMinutes) { this.workloadDelayMinutes = workloadDelayMinutes; }
    public int getCookAdjustmentMinutes() { return cookAdjustmentMinutes; }
    public void setCookAdjustmentMinutes(int cookAdjustmentMinutes) { this.cookAdjustmentMinutes = cookAdjustmentMinutes; }
    public int getKitchenCapacityUsed() { return kitchenCapacityUsed; }
    public void setKitchenCapacityUsed(int kitchenCapacityUsed) { this.kitchenCapacityUsed = kitchenCapacityUsed; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public List<ScheduledDishTask> getTasks() { return tasks; }
    public void setTasks(List<ScheduledDishTask> tasks) { this.tasks = tasks != null ? tasks : new ArrayList<>(); }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
