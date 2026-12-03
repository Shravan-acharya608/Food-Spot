package com.foodspot.dto;

import com.foodspot.model.UserRole;
import jakarta.validation.constraints.NotNull;

public class RoleUpgradeRequest {
    @NotNull
    private UserRole requestedRole;
    private String vehicleDetails;

    public UserRole getRequestedRole() { return requestedRole; }
    public void setRequestedRole(UserRole requestedRole) { this.requestedRole = requestedRole; }
    public String getVehicleDetails() { return vehicleDetails; }
    public void setVehicleDetails(String vehicleDetails) { this.vehicleDetails = vehicleDetails; }
}
