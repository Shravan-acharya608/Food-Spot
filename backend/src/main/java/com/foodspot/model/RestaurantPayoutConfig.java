package com.foodspot.model;

public class RestaurantPayoutConfig {
    private String restaurantId;
    private String ownerUid;
    private String accountHolderName;
    private String bankAccountNumber;
    private String bankAccountLast4;
    private String ifscCode;
    private String upiVpa;
    private String businessType = "proprietorship";
    private String razorpayAccountId;
    private boolean directSettlementEnabled;
    private double platformFeePercent = 0.0;
    private String payoutStatus = "NOT_CONFIGURED"; // NOT_CONFIGURED, BANK_DETAILS_SAVED, ROUTE_ACTIVE
    private String verifiedByAdminUid;
    private long verifiedAt;
    private long updatedAt;

    public RestaurantPayoutConfig() {}

    public String getRestaurantId() { return restaurantId; }
    public void setRestaurantId(String restaurantId) { this.restaurantId = restaurantId; }
    public String getOwnerUid() { return ownerUid; }
    public void setOwnerUid(String ownerUid) { this.ownerUid = ownerUid; }
    public String getAccountHolderName() { return accountHolderName; }
    public void setAccountHolderName(String accountHolderName) { this.accountHolderName = accountHolderName; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }
    public String getBankAccountLast4() { return bankAccountLast4; }
    public void setBankAccountLast4(String bankAccountLast4) { this.bankAccountLast4 = bankAccountLast4; }
    public String getIfscCode() { return ifscCode; }
    public void setIfscCode(String ifscCode) { this.ifscCode = ifscCode; }
    public String getUpiVpa() { return upiVpa; }
    public void setUpiVpa(String upiVpa) { this.upiVpa = upiVpa; }
    public String getBusinessType() { return businessType; }
    public void setBusinessType(String businessType) { this.businessType = businessType; }
    public String getRazorpayAccountId() { return razorpayAccountId; }
    public void setRazorpayAccountId(String razorpayAccountId) { this.razorpayAccountId = razorpayAccountId; }
    public boolean isDirectSettlementEnabled() { return directSettlementEnabled; }
    public void setDirectSettlementEnabled(boolean directSettlementEnabled) { this.directSettlementEnabled = directSettlementEnabled; }
    public double getPlatformFeePercent() { return platformFeePercent; }
    public void setPlatformFeePercent(double platformFeePercent) { this.platformFeePercent = platformFeePercent; }
    public String getPayoutStatus() { return payoutStatus; }
    public void setPayoutStatus(String payoutStatus) { this.payoutStatus = payoutStatus; }
    public String getVerifiedByAdminUid() { return verifiedByAdminUid; }
    public void setVerifiedByAdminUid(String verifiedByAdminUid) { this.verifiedByAdminUid = verifiedByAdminUid; }
    public long getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(long verifiedAt) { this.verifiedAt = verifiedAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
