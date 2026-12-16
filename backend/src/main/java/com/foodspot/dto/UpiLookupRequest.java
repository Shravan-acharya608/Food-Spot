package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class UpiLookupRequest {

    @NotBlank(message = "Owner mobile number is required")
    private String mobileNumber;
    private String preferredApp = "AUTO";

    public String getMobileNumber() { return mobileNumber; }
    public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }
    public String getPreferredApp() { return preferredApp; }
    public void setPreferredApp(String preferredApp) { this.preferredApp = preferredApp; }
}
