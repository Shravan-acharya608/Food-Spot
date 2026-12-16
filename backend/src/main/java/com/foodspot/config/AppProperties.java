package com.foodspot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "foodspot")
public class AppProperties {

    private String firebaseProjectId = "";
    private String firebaseServiceAccountPath = "";
    private String firebaseServiceAccountJson = "";
    private String firebaseDatabaseUrl = "";
    private String frontendOrigin = "http://localhost:5000";
    private String backendPublicUrl = "http://localhost:8080";
    private String frontendPublicUrl = "http://localhost:5000";
    private String initialAdminEmail = "";
    private String initialAdminUid = "";
    private String paymentProvider = "RAZORPAY";
    private String razorpayKeyId = "";
    private String razorpayKeySecret = "";
    private String razorpayWebhookSecret = "";
    private boolean demoPaymentEnabled = false;
    private boolean allowUnsignedWebhooks = false;
    private String emailApiKey = "";
    private String emailApiUrl = "";
    private String emailFrom = "";
    private String mapsApiKey = "";
    private boolean phoneOtpEnabled = false;
    private int rateLimitPerMinute = 60;
    private String qrHmacSecret = "";
    private double taxRatePercent = 5.0;
    private double defaultPackagingFee = 15.0;
    private double defaultDeliveryFee = 35.0;
    private String whatsappVerifyToken = "";
    private String whatsappAccessToken = "";
    private String whatsappPhoneNumberId = "";
    private String whatsappAppSecret = "";
    private String whatsappBusinessNumber = "";
    private String whatsappGraphApiBaseUrl = "https://graph.facebook.com/v20.0";

    public String getFirebaseProjectId() { return firebaseProjectId; }
    public void setFirebaseProjectId(String firebaseProjectId) { this.firebaseProjectId = firebaseProjectId; }
    public String getFirebaseServiceAccountPath() { return firebaseServiceAccountPath; }
    public void setFirebaseServiceAccountPath(String firebaseServiceAccountPath) { this.firebaseServiceAccountPath = firebaseServiceAccountPath; }
    public String getFirebaseServiceAccountJson() { return firebaseServiceAccountJson; }
    public void setFirebaseServiceAccountJson(String firebaseServiceAccountJson) { this.firebaseServiceAccountJson = firebaseServiceAccountJson; }
    public String getFirebaseDatabaseUrl() { return firebaseDatabaseUrl; }
    public void setFirebaseDatabaseUrl(String firebaseDatabaseUrl) { this.firebaseDatabaseUrl = firebaseDatabaseUrl; }
    public String getFrontendOrigin() { return frontendOrigin; }
    public void setFrontendOrigin(String frontendOrigin) { this.frontendOrigin = frontendOrigin; }
    public String getBackendPublicUrl() { return backendPublicUrl; }
    public void setBackendPublicUrl(String backendPublicUrl) { this.backendPublicUrl = backendPublicUrl; }
    public String getFrontendPublicUrl() { return frontendPublicUrl; }
    public void setFrontendPublicUrl(String frontendPublicUrl) { this.frontendPublicUrl = frontendPublicUrl; }
    public String getInitialAdminEmail() { return initialAdminEmail; }
    public void setInitialAdminEmail(String initialAdminEmail) { this.initialAdminEmail = initialAdminEmail; }
    public String getInitialAdminUid() { return initialAdminUid; }
    public void setInitialAdminUid(String initialAdminUid) { this.initialAdminUid = initialAdminUid; }
    public String getPaymentProvider() { return paymentProvider; }
    public void setPaymentProvider(String paymentProvider) { this.paymentProvider = paymentProvider; }
    public String getRazorpayKeyId() { return razorpayKeyId; }
    public void setRazorpayKeyId(String razorpayKeyId) { this.razorpayKeyId = razorpayKeyId; }
    public String getRazorpayKeySecret() { return razorpayKeySecret; }
    public void setRazorpayKeySecret(String razorpayKeySecret) { this.razorpayKeySecret = razorpayKeySecret; }
    public String getRazorpayWebhookSecret() { return razorpayWebhookSecret; }
    public void setRazorpayWebhookSecret(String razorpayWebhookSecret) { this.razorpayWebhookSecret = razorpayWebhookSecret; }
    public boolean isDemoPaymentEnabled() { return demoPaymentEnabled; }
    public void setDemoPaymentEnabled(boolean demoPaymentEnabled) { this.demoPaymentEnabled = demoPaymentEnabled; }
    public boolean isAllowUnsignedWebhooks() { return allowUnsignedWebhooks; }
    public void setAllowUnsignedWebhooks(boolean allowUnsignedWebhooks) { this.allowUnsignedWebhooks = allowUnsignedWebhooks; }
    public String getEmailApiKey() { return emailApiKey; }
    public void setEmailApiKey(String emailApiKey) { this.emailApiKey = emailApiKey; }
    public String getEmailApiUrl() { return emailApiUrl; }
    public void setEmailApiUrl(String emailApiUrl) { this.emailApiUrl = emailApiUrl; }
    public String getEmailFrom() { return emailFrom; }
    public void setEmailFrom(String emailFrom) { this.emailFrom = emailFrom; }
    public String getMapsApiKey() { return mapsApiKey; }
    public void setMapsApiKey(String mapsApiKey) { this.mapsApiKey = mapsApiKey; }
    public boolean isPhoneOtpEnabled() { return phoneOtpEnabled; }
    public void setPhoneOtpEnabled(boolean phoneOtpEnabled) { this.phoneOtpEnabled = phoneOtpEnabled; }
    public int getRateLimitPerMinute() { return rateLimitPerMinute; }
    public void setRateLimitPerMinute(int rateLimitPerMinute) { this.rateLimitPerMinute = rateLimitPerMinute; }
    public String getQrHmacSecret() { return qrHmacSecret; }
    public void setQrHmacSecret(String qrHmacSecret) { this.qrHmacSecret = qrHmacSecret; }
    public double getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(double taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public double getDefaultPackagingFee() { return defaultPackagingFee; }
    public void setDefaultPackagingFee(double defaultPackagingFee) { this.defaultPackagingFee = defaultPackagingFee; }
    public double getDefaultDeliveryFee() { return defaultDeliveryFee; }
    public void setDefaultDeliveryFee(double defaultDeliveryFee) { this.defaultDeliveryFee = defaultDeliveryFee; }
    public String getWhatsappVerifyToken() { return whatsappVerifyToken; }
    public void setWhatsappVerifyToken(String whatsappVerifyToken) { this.whatsappVerifyToken = whatsappVerifyToken; }
    public String getWhatsappAccessToken() { return whatsappAccessToken; }
    public void setWhatsappAccessToken(String whatsappAccessToken) { this.whatsappAccessToken = whatsappAccessToken; }
    public String getWhatsappPhoneNumberId() { return whatsappPhoneNumberId; }
    public void setWhatsappPhoneNumberId(String whatsappPhoneNumberId) { this.whatsappPhoneNumberId = whatsappPhoneNumberId; }
    public String getWhatsappAppSecret() { return whatsappAppSecret; }
    public void setWhatsappAppSecret(String whatsappAppSecret) { this.whatsappAppSecret = whatsappAppSecret; }
    public String getWhatsappBusinessNumber() { return whatsappBusinessNumber; }
    public void setWhatsappBusinessNumber(String whatsappBusinessNumber) { this.whatsappBusinessNumber = whatsappBusinessNumber; }
    public String getWhatsappGraphApiBaseUrl() { return whatsappGraphApiBaseUrl; }
    public void setWhatsappGraphApiBaseUrl(String whatsappGraphApiBaseUrl) { this.whatsappGraphApiBaseUrl = whatsappGraphApiBaseUrl; }

    public boolean isWhatsappConfigured() {
        return whatsappAccessToken != null && !whatsappAccessToken.isBlank()
                && whatsappPhoneNumberId != null && !whatsappPhoneNumberId.isBlank();
    }

    public boolean isWhatsappBusinessNumberConfigured() {
        if (whatsappBusinessNumber == null || whatsappBusinessNumber.isBlank()) {
            return false;
        }
        String digits = whatsappBusinessNumber.replaceAll("[^0-9]", "");
        return digits.length() >= 8 && !"919000000000".equals(digits);
    }

    public boolean isRazorpayConfigured() {
        return razorpayKeyId != null && !razorpayKeyId.isBlank()
                && razorpayKeySecret != null && !razorpayKeySecret.isBlank();
    }

    public boolean isQrSecretStrong() {
        return qrHmacSecret != null
                && qrHmacSecret.trim().length() >= 32
                && !qrHmacSecret.contains("change-me")
                && !qrHmacSecret.contains("replace-with");
    }

    public boolean isEmailProviderConfigured() {
        return emailApiKey != null && !emailApiKey.isBlank()
                && emailApiUrl != null && !emailApiUrl.isBlank();
    }

    public boolean isMapsConfigured() {
        return mapsApiKey != null && !mapsApiKey.isBlank();
    }
}
