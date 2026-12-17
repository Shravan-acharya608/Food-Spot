package com.foodspot.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class UserProfile {
    private String uid;
    private String fullName;
    private String email;
    private String phone;
    private String profileImageUrl;
    private List<UserRole> roles = new ArrayList<>();
    private AccountStatus accountStatus = AccountStatus.ACTIVE;
    private String suspensionReason;
    private List<String> authProviders = new ArrayList<>();
    private boolean emailVerified;
    private boolean phoneVerified;
    private List<String> fcmTokens = new ArrayList<>();
    private Map<String, Boolean> notificationPreferences = new HashMap<>();
    private String vehicleDetails;
    private boolean deliveryAvailable;
    private long createdAt;
    private long updatedAt;

    public UserProfile() {}

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getProfileImageUrl() { return profileImageUrl; }
    public void setProfileImageUrl(String profileImageUrl) { this.profileImageUrl = profileImageUrl; }
    public List<UserRole> getRoles() { return roles; }
    public void setRoles(List<UserRole> roles) { this.roles = roles != null ? roles : new ArrayList<>(); }
    public AccountStatus getAccountStatus() { return accountStatus; }
    public void setAccountStatus(AccountStatus accountStatus) { this.accountStatus = accountStatus != null ? accountStatus : AccountStatus.ACTIVE; }
    public String getSuspensionReason() { return suspensionReason; }
    public void setSuspensionReason(String suspensionReason) { this.suspensionReason = suspensionReason; }
    public List<String> getAuthProviders() { return authProviders; }
    public void setAuthProviders(List<String> authProviders) { this.authProviders = authProviders != null ? authProviders : new ArrayList<>(); }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }
    public boolean isPhoneVerified() { return phoneVerified; }
    public void setPhoneVerified(boolean phoneVerified) { this.phoneVerified = phoneVerified; }
    public List<String> getFcmTokens() { return fcmTokens; }
    public void setFcmTokens(List<String> fcmTokens) { this.fcmTokens = fcmTokens != null ? fcmTokens : new ArrayList<>(); }
    public Map<String, Boolean> getNotificationPreferences() { return notificationPreferences; }
    public void setNotificationPreferences(Map<String, Boolean> notificationPreferences) { this.notificationPreferences = notificationPreferences != null ? notificationPreferences : new HashMap<>(); }
    public String getVehicleDetails() { return vehicleDetails; }
    public void setVehicleDetails(String vehicleDetails) { this.vehicleDetails = vehicleDetails; }
    public boolean isDeliveryAvailable() { return deliveryAvailable; }
    public void setDeliveryAvailable(boolean deliveryAvailable) { this.deliveryAvailable = deliveryAvailable; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
