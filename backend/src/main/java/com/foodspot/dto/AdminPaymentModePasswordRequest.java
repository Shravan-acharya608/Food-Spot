package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for setting or rotating the Platform Admin payment mode toggle password.
 */
public class AdminPaymentModePasswordRequest {

    private String currentPassword;

    @NotBlank(message = "New payment mode password is required")
    @Size(min = 8, max = 128, message = "Payment mode password must be between 8 and 128 characters")
    private String newPassword;

    public String getCurrentPassword() { return currentPassword; }
    public void setCurrentPassword(String currentPassword) { this.currentPassword = currentPassword; }
    public String getNewPassword() { return newPassword; }
    public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
}
