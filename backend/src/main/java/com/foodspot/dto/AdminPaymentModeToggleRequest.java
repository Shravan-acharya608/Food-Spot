package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload for toggling the gateway between Live Production Razorpay and Admin Testing Demo mode.
 */
public class AdminPaymentModeToggleRequest {

    @NotNull(message = "demoPaymentsEnabled flag is required")
    private Boolean demoPaymentsEnabled;

    @NotBlank(message = "Admin payment mode password is required")
    private String password;

    public Boolean getDemoPaymentsEnabled() { return demoPaymentsEnabled; }
    public void setDemoPaymentsEnabled(Boolean demoPaymentsEnabled) { this.demoPaymentsEnabled = demoPaymentsEnabled; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
