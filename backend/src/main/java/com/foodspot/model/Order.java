package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class Order {
    private String id;
    private String orderNumber;
    private String invoiceNumber;
    private String customerUid;
    private String customerName;
    private String customerEmail;
    private String customerPhone;
    private String restaurantId;
    private String restaurantName;
    private String restaurantAddress;
    private String restaurantPhone;
    private OrderType orderType;
    private OrderStatus status = OrderStatus.PLACED;
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;
    private PaymentMethod paymentMethod;
    private String paymentChannel;
    private String upiTransactionRef;
    private boolean payOnArrivalNotice = false;
    private String customerArrivalMessage;
    private List<OrderItemSnapshot> itemsSnapshot = new ArrayList<>();
    private double subtotal;
    private double discount;
    private String couponCode;
    private double tax;
    private double deliveryFee;
    private double packagingFee;
    private double total;
    private UserAddress addressSnapshot;
    private String deliveryInstructions;
    private String pickupTime;
    private String dineInSessionId;
    private String tableId;
    private String tableReference;
    private OrderSource source = OrderSource.DIRECT;
    private int estimatedPreparationTimeMinutes = 25;
    private boolean advanceOrder = false;
    private long expectedArrivalAt;
    private String expectedArrivalDisplay;
    private long scheduledPrepStartAt;
    private long estimatedReadyAt;
    private boolean arrivalConfirmed = false;
    private long arrivalConfirmedAt;
    private boolean servingRequested = false;
    private String linkedReservationId;
    private String linkedReservationCode;
    private int delayMinutes = 0;
    private String rejectionReason;
    private String cancellationReason;
    private String kitchenDelayNote;
    private String unavailableIngredientNote;
    private boolean inventoryDeducted = false;
    private String idempotencyKey;
    private long createdAt;
    private long updatedAt;

    public Order() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public String getCustomerUid() { return customerUid; }
    public void setCustomerUid(String customerUid) { this.customerUid = customerUid; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getRestaurantName() { return restaurantName; }
    public void setRestaurantName(String restaurantName) { this.restaurantName = restaurantName; }
    public String getRestaurantAddress() { return restaurantAddress; }
    public void setRestaurantAddress(String restaurantAddress) { this.restaurantAddress = restaurantAddress; }
    public String getRestaurantPhone() { return restaurantPhone; }
    public void setRestaurantPhone(String restaurantPhone) { this.restaurantPhone = restaurantPhone; }
    public OrderType getOrderType() { return orderType; }
    public void setOrderType(OrderType orderType) { this.orderType = orderType; }
    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public PaymentStatus getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(PaymentStatus paymentStatus) { this.paymentStatus = paymentStatus; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getPaymentChannel() { return paymentChannel; }
    public void setPaymentChannel(String paymentChannel) { this.paymentChannel = paymentChannel; }
    public String getUpiTransactionRef() { return upiTransactionRef; }
    public void setUpiTransactionRef(String upiTransactionRef) { this.upiTransactionRef = upiTransactionRef; }
    public boolean isPayOnArrivalNotice() { return payOnArrivalNotice; }
    public void setPayOnArrivalNotice(boolean payOnArrivalNotice) { this.payOnArrivalNotice = payOnArrivalNotice; }
    public String getCustomerArrivalMessage() { return customerArrivalMessage; }
    public void setCustomerArrivalMessage(String customerArrivalMessage) { this.customerArrivalMessage = customerArrivalMessage; }
    public List<OrderItemSnapshot> getItemsSnapshot() { return itemsSnapshot; }
    public void setItemsSnapshot(List<OrderItemSnapshot> itemsSnapshot) { this.itemsSnapshot = itemsSnapshot != null ? itemsSnapshot : new ArrayList<>(); }
    public double getSubtotal() { return subtotal; }
    public void setSubtotal(double subtotal) { this.subtotal = subtotal; }
    public double getDiscount() { return discount; }
    public void setDiscount(double discount) { this.discount = discount; }
    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
    public double getTax() { return tax; }
    public void setTax(double tax) { this.tax = tax; }
    public double getDeliveryFee() { return deliveryFee; }
    public void setDeliveryFee(double deliveryFee) { this.deliveryFee = deliveryFee; }
    public double getPackagingFee() { return packagingFee; }
    public void setPackagingFee(double packagingFee) { this.packagingFee = packagingFee; }
    public double getTotal() { return total; }
    public void setTotal(double total) { this.total = total; }
    public UserAddress getAddressSnapshot() { return addressSnapshot; }
    public void setAddressSnapshot(UserAddress addressSnapshot) { this.addressSnapshot = addressSnapshot; }
    public String getDeliveryInstructions() { return deliveryInstructions; }
    public void setDeliveryInstructions(String deliveryInstructions) { this.deliveryInstructions = deliveryInstructions; }
    public String getPickupTime() { return pickupTime; }
    public void setPickupTime(String pickupTime) { this.pickupTime = pickupTime; }
    public String getDineInSessionId() { return dineInSessionId; }
    public void setDineInSessionId(String dineInSessionId) { this.dineInSessionId = dineInSessionId; }
    public String getTableId() { return tableId; }
    public void setTableId(String tableId) { this.tableId = tableId; }
    public String getTableReference() { return tableReference; }
    public void setTableReference(String tableReference) { this.tableReference = tableReference; }
    public OrderSource getSource() { return source; }
    public void setSource(OrderSource source) { this.source = source; }
    public int getEstimatedPreparationTimeMinutes() { return estimatedPreparationTimeMinutes; }
    public void setEstimatedPreparationTimeMinutes(int estimatedPreparationTimeMinutes) { this.estimatedPreparationTimeMinutes = estimatedPreparationTimeMinutes; }
    public boolean isAdvanceOrder() { return advanceOrder; }
    public void setAdvanceOrder(boolean advanceOrder) { this.advanceOrder = advanceOrder; }
    public long getExpectedArrivalAt() { return expectedArrivalAt; }
    public void setExpectedArrivalAt(long expectedArrivalAt) { this.expectedArrivalAt = expectedArrivalAt; }
    public String getExpectedArrivalDisplay() { return expectedArrivalDisplay; }
    public void setExpectedArrivalDisplay(String expectedArrivalDisplay) { this.expectedArrivalDisplay = expectedArrivalDisplay; }
    public long getScheduledPrepStartAt() { return scheduledPrepStartAt; }
    public void setScheduledPrepStartAt(long scheduledPrepStartAt) { this.scheduledPrepStartAt = scheduledPrepStartAt; }
    public long getEstimatedReadyAt() { return estimatedReadyAt; }
    public void setEstimatedReadyAt(long estimatedReadyAt) { this.estimatedReadyAt = estimatedReadyAt; }
    public boolean isArrivalConfirmed() { return arrivalConfirmed; }
    public void setArrivalConfirmed(boolean arrivalConfirmed) { this.arrivalConfirmed = arrivalConfirmed; }
    public long getArrivalConfirmedAt() { return arrivalConfirmedAt; }
    public void setArrivalConfirmedAt(long arrivalConfirmedAt) { this.arrivalConfirmedAt = arrivalConfirmedAt; }
    public boolean isServingRequested() { return servingRequested; }
    public void setServingRequested(boolean servingRequested) { this.servingRequested = servingRequested; }
    public String getLinkedReservationId() { return linkedReservationId; }
    public void setLinkedReservationId(String linkedReservationId) { this.linkedReservationId = linkedReservationId; }
    public String getLinkedReservationCode() { return linkedReservationCode; }
    public void setLinkedReservationCode(String linkedReservationCode) { this.linkedReservationCode = linkedReservationCode; }
    public int getDelayMinutes() { return delayMinutes; }
    public void setDelayMinutes(int delayMinutes) { this.delayMinutes = delayMinutes; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }
    public String getKitchenDelayNote() { return kitchenDelayNote; }
    public void setKitchenDelayNote(String kitchenDelayNote) { this.kitchenDelayNote = kitchenDelayNote; }
    public String getUnavailableIngredientNote() { return unavailableIngredientNote; }
    public void setUnavailableIngredientNote(String unavailableIngredientNote) { this.unavailableIngredientNote = unavailableIngredientNote; }
    public boolean isInventoryDeducted() { return inventoryDeducted; }
    public void setInventoryDeducted(boolean inventoryDeducted) { this.inventoryDeducted = inventoryDeducted; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
