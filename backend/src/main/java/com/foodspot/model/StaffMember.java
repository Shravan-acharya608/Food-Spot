package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class StaffMember {
    private String uid;
    private String restaurantId;
    private String fullName;
    private String email;
    private UserRole role;
    private List<StaffPermission> permissions = new ArrayList<>();
    private boolean active = true;
    private long assignedAt;

    public StaffMember() {}

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
    public List<StaffPermission> getPermissions() { return permissions; }
    public void setPermissions(List<StaffPermission> permissions) { this.permissions = permissions != null ? permissions : new ArrayList<>(); }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public long getAssignedAt() { return assignedAt; }
    public void setAssignedAt(long assignedAt) { this.assignedAt = assignedAt; }
}
