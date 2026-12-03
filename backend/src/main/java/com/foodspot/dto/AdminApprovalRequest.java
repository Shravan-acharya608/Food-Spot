package com.foodspot.dto;

import com.foodspot.model.RestaurantApprovalStatus;
import jakarta.validation.constraints.NotNull;

public class AdminApprovalRequest {
    @NotNull
    private RestaurantApprovalStatus approvalStatus;
    private String reason;
    private Boolean featured;

    public RestaurantApprovalStatus getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(RestaurantApprovalStatus approvalStatus) { this.approvalStatus = approvalStatus; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Boolean getFeatured() { return featured; }
    public void setFeatured(Boolean featured) { this.featured = featured; }
}
