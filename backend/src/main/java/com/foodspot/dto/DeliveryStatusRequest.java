package com.foodspot.dto;

import com.foodspot.model.DeliveryAssignmentStatus;
import jakarta.validation.constraints.NotNull;

public class DeliveryStatusRequest {
    @NotNull
    private DeliveryAssignmentStatus status;
    private String reason;
    private String otp;

    public DeliveryAssignmentStatus getStatus() { return status; }
    public void setStatus(DeliveryAssignmentStatus status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getOtp() { return otp; }
    public void setOtp(String otp) { this.otp = otp; }
}
