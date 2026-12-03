package com.foodspot.dto;

import com.foodspot.model.AccountStatus;
import com.foodspot.model.UserRole;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public class AdminUserStatusRequest {
    @NotNull
    private AccountStatus accountStatus;
    private List<UserRole> roles;
    private String reason;

    public AccountStatus getAccountStatus() { return accountStatus; }
    public void setAccountStatus(AccountStatus accountStatus) { this.accountStatus = accountStatus; }
    public List<UserRole> getRoles() { return roles; }
    public void setRoles(List<UserRole> roles) { this.roles = roles; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
