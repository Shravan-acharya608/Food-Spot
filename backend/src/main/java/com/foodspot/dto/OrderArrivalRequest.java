package com.foodspot.dto;

public class OrderArrivalRequest {
    private String tableId;
    private String tableNumber;
    private String qrToken;
    private String reservationId;
    private boolean requestServing = true;

    public String getTableId() { return tableId; }
    public void setTableId(String tableId) { this.tableId = tableId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public String getQrToken() { return qrToken; }
    public void setQrToken(String qrToken) { this.qrToken = qrToken; }
    public String getReservationId() { return reservationId; }
    public void setReservationId(String reservationId) { this.reservationId = reservationId; }
    public boolean isRequestServing() { return requestServing; }
    public void setRequestServing(boolean requestServing) { this.requestServing = requestServing; }
}
