package com.foodspot.dto;

import com.foodspot.model.TableStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public class TableRequest {
    @NotBlank
    private String tableNumber;
    @Min(1)
    private int capacity = 4;
    private String section = "Main Hall";
    private TableStatus status = TableStatus.AVAILABLE;
    private boolean active = true;

    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }
    public TableStatus getStatus() { return status; }
    public void setStatus(TableStatus status) { this.status = status; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
