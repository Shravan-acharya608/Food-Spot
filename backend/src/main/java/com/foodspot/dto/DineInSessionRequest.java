package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class DineInSessionRequest {
    @NotBlank
    private String qrToken;

    public String getQrToken() { return qrToken; }
    public void setQrToken(String qrToken) { this.qrToken = qrToken; }
}
