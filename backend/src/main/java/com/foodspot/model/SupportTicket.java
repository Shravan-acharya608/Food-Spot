package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class SupportTicket {
    private String id;
    private String createdByUid;
    private String createdByName;
    private String restaurantId;
    private String orderId;
    private String category;
    private String subject;
    private String description;
    private TicketStatus status = TicketStatus.OPEN;
    private List<TicketMessage> messages = new ArrayList<>();
    private long createdAt;
    private long updatedAt;

    public static class TicketMessage {
        private String id;
        private String senderUid;
        private String senderName;
        private String senderRole;
        private String message;
        private long createdAt;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getSenderUid() { return senderUid; }
        public void setSenderUid(String senderUid) { this.senderUid = senderUid; }
        public String getSenderName() { return senderName; }
        public void setSenderName(String senderName) { this.senderName = senderName; }
        public String getSenderRole() { return senderRole; }
        public void setSenderRole(String senderRole) { this.senderRole = senderRole; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        public long getCreatedAt() { return createdAt; }
        public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    }

    public SupportTicket() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getCreatedByUid() { return createdByUid; }
    public void setCreatedByUid(String createdByUid) { this.createdByUid = createdByUid; }
    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public TicketStatus getStatus() { return status; }
    public void setStatus(TicketStatus status) { this.status = status; }
    public List<TicketMessage> getMessages() { return messages; }
    public void setMessages(List<TicketMessage> messages) { this.messages = messages != null ? messages : new ArrayList<>(); }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
