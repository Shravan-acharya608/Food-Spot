package com.foodspot.dto;

import com.foodspot.model.StaffPermission;
import com.foodspot.model.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public class StaffAssignRequest {
    @NotBlank
    @Email
    private String email;
    @NotNull
    private UserRole role;
    private List<StaffPermission> permissions;
    private boolean active = true;

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
    public List<StaffPermission> getPermissions() { return permissions; }
    public void setPermissions(List<StaffPermission> permissions) { this.permissions = permissions; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
