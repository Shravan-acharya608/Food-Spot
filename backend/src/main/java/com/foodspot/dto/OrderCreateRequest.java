package com.foodspot.dto;

import com.foodspot.model.OrderSource;
import com.foodspot.model.OrderType;
import com.foodspot.model.PaymentMethod;
import jakarta.validation.constraints.NotNull;

public class OrderCreateRequest {
    @NotNull
    private OrderType orderType;
    @NotNull
    private PaymentMethod paymentMethod;
    private String addressId;
    private String deliveryInstructions;
    private String pickupTime;
    private String dineInSessionId;
    private String tableId;
    private String tableNumber;
    private Boolean advanceOrder;
    private String expectedArrivalTime;
    private String linkedReservationId;
    private String paymentChannel;
    private String customerArrivalMessage;
    private String couponCode;
    private OrderSource source = OrderSource.DIRECT;
    private String idempotencyKey;

    public OrderType getOrderType() { return orderType; }
    public void setOrderType(OrderType orderType) { this.orderType = orderType; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getAddressId() { return addressId; }
    public void setAddressId(String addressId) { this.addressId = addressId; }
    public String getDeliveryInstructions() { return deliveryInstructions; }
    public void setDeliveryInstructions(String deliveryInstructions) { this.deliveryInstructions = deliveryInstructions; }
    public String getPickupTime() { return pickupTime; }
    public void setPickupTime(String pickupTime) { this.pickupTime = pickupTime; }
    public String getDineInSessionId() { return dineInSessionId; }
    public void setDineInSessionId(String dineInSessionId) { this.dineInSessionId = dineInSessionId; }
    public String getTableId() { return tableId; }
    public void setTableId(String tableId) { this.tableId = tableId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public Boolean getAdvanceOrder() { return advanceOrder; }
    public void setAdvanceOrder(Boolean advanceOrder) { this.advanceOrder = advanceOrder; }
    public String getExpectedArrivalTime() { return expectedArrivalTime; }
    public void setExpectedArrivalTime(String expectedArrivalTime) { this.expectedArrivalTime = expectedArrivalTime; }
    public String getLinkedReservationId() { return linkedReservationId; }
    public void setLinkedReservationId(String linkedReservationId) { this.linkedReservationId = linkedReservationId; }
    public String getPaymentChannel() { return paymentChannel; }
    public void setPaymentChannel(String paymentChannel) { this.paymentChannel = paymentChannel; }
    public String getCustomerArrivalMessage() { return customerArrivalMessage; }
    public void setCustomerArrivalMessage(String customerArrivalMessage) { this.customerArrivalMessage = customerArrivalMessage; }
    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
    public OrderSource getSource() { return source; }
    public void setSource(OrderSource source) { this.source = source; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}
