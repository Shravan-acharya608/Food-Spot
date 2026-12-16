package com.foodspot.dto;

import jakarta.validation.constraints.NotBlank;

public class PayoutSetupRequest {
    @NotBlank(message = "Account holder name is required")
    private String accountHolderName;
    private String bankAccountNumber;
    @NotBlank(message = "IFSC code is required")
    private String ifscCode;
    private String upiVpa;
    private String businessType = "proprietorship";
    private String razorpayAccountId;

    public String getAccountHolderName() { return accountHolderName; }
    public void setAccountHolderName(String accountHolderName) { this.accountHolderName = accountHolderName; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }
    public String getIfscCode() { return ifscCode; }
    public void setIfscCode(String ifscCode) { this.ifscCode = ifscCode; }
    public String getUpiVpa() { return upiVpa; }
    public void setUpiVpa(String upiVpa) { this.upiVpa = upiVpa; }
    public String getBusinessType() { return businessType; }
    public void setBusinessType(String businessType) { this.businessType = businessType; }
    public String getRazorpayAccountId() { return razorpayAccountId; }
    public void setRazorpayAccountId(String razorpayAccountId) { this.razorpayAccountId = razorpayAccountId; }
}
