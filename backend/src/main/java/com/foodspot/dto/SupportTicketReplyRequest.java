package com.foodspot.dto;

import com.foodspot.model.TicketStatus;
import jakarta.validation.constraints.NotBlank;

public class SupportTicketReplyRequest {
    @NotBlank
    private String message;
    private TicketStatus status;

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public TicketStatus getStatus() { return status; }
    public void setStatus(TicketStatus status) { this.status = status; }
}
