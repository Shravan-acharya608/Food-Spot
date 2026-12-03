package com.foodspot.model;

public class DeliveryAssignment {
    private String id;
    private String orderId;
    private String orderNumber;
    private String restaurantId;
    private String restaurantName;
    private String restaurantPickupAddress;
    private String restaurantPhone;
    private String customerUid;
    private String customerName;
    private String customerPhone;
    private UserAddress deliveryAddress;
    private String deliveryInstructions;
    private String deliveryPartnerUid;
    private String deliveryPartnerName;
    private DeliveryAssignmentStatus status = DeliveryAssignmentStatus.ASSIGNED;
    private String declineReason;
    private String deliveryOtpHash;
    private String deliveryOtpHintForCustomer;
    private double partnerEarning;
    private long pickupTime;
    private long deliveryTime;
    private long createdAt;
    private long updatedAt;

    public DeliveryAssignment() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getRestaurantName() { return restaurantName; }
    public void setRestaurantName(String restaurantName) { this.restaurantName = restaurantName; }
    public String getRestaurantPickupAddress() { return restaurantPickupAddress; }
    public void setRestaurantPickupAddress(String restaurantPickupAddress) { this.restaurantPickupAddress = restaurantPickupAddress; }
    public String getRestaurantPhone() { return restaurantPhone; }
    public void setRestaurantPhone(String restaurantPhone) { this.restaurantPhone = restaurantPhone; }
    public String getCustomerUid() { return customerUid; }
    public void setCustomerUid(String customerUid) { this.customerUid = customerUid; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public UserAddress getDeliveryAddress() { return deliveryAddress; }
    public void setDeliveryAddress(UserAddress deliveryAddress) { this.deliveryAddress = deliveryAddress; }
    public String getDeliveryInstructions() { return deliveryInstructions; }
    public void setDeliveryInstructions(String deliveryInstructions) { this.deliveryInstructions = deliveryInstructions; }
    public String getDeliveryPartnerUid() { return deliveryPartnerUid; }
    public void setDeliveryPartnerUid(String deliveryPartnerUid) { this.deliveryPartnerUid = deliveryPartnerUid; }
    public String getDeliveryPartnerName() { return deliveryPartnerName; }
    public void setDeliveryPartnerName(String deliveryPartnerName) { this.deliveryPartnerName = deliveryPartnerName; }
    public DeliveryAssignmentStatus getStatus() { return status; }
    public void setStatus(DeliveryAssignmentStatus status) { this.status = status; }
    public String getDeclineReason() { return declineReason; }
    public void setDeclineReason(String declineReason) { this.declineReason = declineReason; }
    public String getDeliveryOtpHash() { return deliveryOtpHash; }
    public void setDeliveryOtpHash(String deliveryOtpHash) { this.deliveryOtpHash = deliveryOtpHash; }
    public String getDeliveryOtpHintForCustomer() { return deliveryOtpHintForCustomer; }
    public void setDeliveryOtpHintForCustomer(String deliveryOtpHintForCustomer) { this.deliveryOtpHintForCustomer = deliveryOtpHintForCustomer; }
    public double getPartnerEarning() { return partnerEarning; }
    public void setPartnerEarning(double partnerEarning) { this.partnerEarning = partnerEarning; }
    public long getPickupTime() { return pickupTime; }
    public void setPickupTime(long pickupTime) { this.pickupTime = pickupTime; }
    public long getDeliveryTime() { return deliveryTime; }
    public void setDeliveryTime(long deliveryTime) { this.deliveryTime = deliveryTime; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
