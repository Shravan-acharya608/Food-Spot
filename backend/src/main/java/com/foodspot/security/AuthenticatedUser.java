package com.foodspot.security;

import com.foodspot.model.AccountStatus;
import com.foodspot.model.UserProfile;
import com.foodspot.model.UserRole;

import java.util.List;

public class AuthenticatedUser {
    private final String uid;
    private final String email;
    private final String fullName;
    private final boolean emailVerified;
    private final List<UserRole> roles;
    private final AccountStatus accountStatus;
    private final UserProfile profile;

    public AuthenticatedUser(UserProfile profile, boolean emailVerified) {
        this.uid = profile.getUid();
        this.email = profile.getEmail();
        this.fullName = profile.getFullName();
        this.emailVerified = emailVerified;
        this.roles = profile.getRoles();
        this.accountStatus = profile.getAccountStatus();
        this.profile = profile;
    }

    public String getUid() { return uid; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public boolean isEmailVerified() { return emailVerified; }
    public List<UserRole> getRoles() { return roles; }
    public AccountStatus getAccountStatus() { return accountStatus; }
    public UserProfile getProfile() { return profile; }

    public boolean hasRole(UserRole role) {
        return roles != null && roles.contains(role);
    }

    public boolean isAdmin() {
        return hasRole(UserRole.PLATFORM_ADMIN);
    }

    public boolean hasNonCustomerRole() {
        return roles != null && roles.stream().anyMatch(r -> r != UserRole.CUSTOMER);
    }

    public boolean isPureCustomer() {
        return hasRole(UserRole.CUSTOMER) && !hasNonCustomerRole();
    }
}
