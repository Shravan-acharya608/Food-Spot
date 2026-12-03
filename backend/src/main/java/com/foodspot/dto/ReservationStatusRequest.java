package com.foodspot.dto;

import com.foodspot.model.ReservationStatus;
import jakarta.validation.constraints.NotNull;

public class ReservationStatusRequest {
    @NotNull
    private ReservationStatus status;
    private String rejectionReason;
    private String date;
    private String time;
    private Integer guestCount;

    public ReservationStatus getStatus() { return status; }
    public void setStatus(ReservationStatus status) { this.status = status; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }
    public String getTime() { return time; }
    public void setTime(String time) { this.time = time; }
    public Integer getGuestCount() { return guestCount; }
    public void setGuestCount(Integer guestCount) { this.guestCount = guestCount; }
}
