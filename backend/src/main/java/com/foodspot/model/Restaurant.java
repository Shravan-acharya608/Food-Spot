package com.foodspot.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Restaurant {
    private String id;
    private String ownerUid;
    private String name;
    private String slug;
    private String description;
    private String logoUrl;
    private String coverImageUrl;
    private List<String> cuisineTypes = new ArrayList<>();
    private RestaurantAddress address = new RestaurantAddress();
    private RestaurantContact contact = new RestaurantContact();
    private Map<String, OpeningHoursWindow> openingHours = new HashMap<>();
    private List<String> weeklyHolidays = new ArrayList<>();
    private List<String> specialHolidayDates = new ArrayList<>();
    private DeliverySettings deliverySettings = new DeliverySettings();
    private OrderingOptions orderingOptions = new OrderingOptions();
    private RestaurantApprovalStatus approvalStatus = RestaurantApprovalStatus.PENDING_APPROVAL;
    private String rejectionReason;
    private boolean active = true;
    private boolean temporarilyClosed = false;
    private boolean vegOnly = false;
    private String priceTier = "$$";
    private double rating = 0.0;
    private int reviewCount = 0;
    private int popularityScore = 0;
    private boolean featured = false;
    private VendorType vendorType = VendorType.RESTAURANT;
    private int kitchenConcurrentCapacity = 3;
    private int kitchenBusyExtraMinutes = 0;
    private String whatsappPhone;
    private String merchantUpiId;
    private String timezone = "Asia/Kolkata";
    private boolean googleBusinessSetupCompleted = false;
    private long googleBusinessSetupCompletedAt;
    private long createdAt;
    private long updatedAt;

    public static class RestaurantAddress {
        private String fullAddress;
        private String city;
        private String state;
        private String postalCode;
        private Double latitude;
        private Double longitude;

        public String getFullAddress() { return fullAddress; }
        public void setFullAddress(String fullAddress) { this.fullAddress = fullAddress; }
        public String getCity() { return city; }
        public void setCity(String city) { this.city = city; }
        public String getState() { return state; }
        public void setState(String state) { this.state = state; }
        public String getPostalCode() { return postalCode; }
        public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
        public Double getLatitude() { return latitude; }
        public void setLatitude(Double latitude) { this.latitude = latitude; }
        public Double getLongitude() { return longitude; }
        public void setLongitude(Double longitude) { this.longitude = longitude; }
    }

    public static class RestaurantContact {
        private String ownerName;
        private String phone;
        private String email;

        public String getOwnerName() { return ownerName; }
        public void setOwnerName(String ownerName) { this.ownerName = ownerName; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
    }

    public static class OpeningHoursWindow {
        private boolean open = true;
        private String openTime = "09:00";
        private String closeTime = "22:30";

        public boolean isOpen() { return open; }
        public void setOpen(boolean open) { this.open = open; }
        public String getOpenTime() { return openTime; }
        public void setOpenTime(String openTime) { this.openTime = openTime; }
        public String getCloseTime() { return closeTime; }
        public void setCloseTime(String closeTime) { this.closeTime = closeTime; }
    }

    public static class DeliverySettings {
        private double deliveryRadiusKm = 8.0;
        private double minimumOrder = 100.0;
        private double deliveryFee = 35.0;
        private double packagingFee = 15.0;
        private int estimatedPreparationMinutes = 25;

        public double getDeliveryRadiusKm() { return deliveryRadiusKm; }
        public void setDeliveryRadiusKm(double deliveryRadiusKm) { this.deliveryRadiusKm = deliveryRadiusKm; }
        public double getMinimumOrder() { return minimumOrder; }
        public void setMinimumOrder(double minimumOrder) { this.minimumOrder = minimumOrder; }
        public double getDeliveryFee() { return deliveryFee; }
        public void setDeliveryFee(double deliveryFee) { this.deliveryFee = deliveryFee; }
        public double getPackagingFee() { return packagingFee; }
        public void setPackagingFee(double packagingFee) { this.packagingFee = packagingFee; }
        public int getEstimatedPreparationMinutes() { return estimatedPreparationMinutes; }
        public void setEstimatedPreparationMinutes(int estimatedPreparationMinutes) { this.estimatedPreparationMinutes = estimatedPreparationMinutes; }
    }

    public static class OrderingOptions {
        private boolean deliveryAvailable = true;
        private boolean takeawayAvailable = true;
        private boolean dineInAvailable = true;
        private boolean reservationsAvailable = true;

        public boolean isDeliveryAvailable() { return deliveryAvailable; }
        public void setDeliveryAvailable(boolean deliveryAvailable) { this.deliveryAvailable = deliveryAvailable; }
        public boolean isTakeawayAvailable() { return takeawayAvailable; }
        public void setTakeawayAvailable(boolean takeawayAvailable) { this.takeawayAvailable = takeawayAvailable; }
        public boolean isDineInAvailable() { return dineInAvailable; }
        public void setDineInAvailable(boolean dineInAvailable) { this.dineInAvailable = dineInAvailable; }
        public boolean isReservationsAvailable() { return reservationsAvailable; }
        public void setReservationsAvailable(boolean reservationsAvailable) { this.reservationsAvailable = reservationsAvailable; }
    }

    public Restaurant() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOwnerUid() { return ownerUid; }
    public void setOwnerUid(String ownerUid) { this.ownerUid = ownerUid; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }
    public String getCoverImageUrl() { return coverImageUrl; }
    public void setCoverImageUrl(String coverImageUrl) { this.coverImageUrl = coverImageUrl; }
    public List<String> getCuisineTypes() { return cuisineTypes; }
    public void setCuisineTypes(List<String> cuisineTypes) { this.cuisineTypes = cuisineTypes != null ? cuisineTypes : new ArrayList<>(); }
    public RestaurantAddress getAddress() { return address; }
    public void setAddress(RestaurantAddress address) { this.address = address != null ? address : new RestaurantAddress(); }
    public RestaurantContact getContact() { return contact; }
    public void setContact(RestaurantContact contact) { this.contact = contact != null ? contact : new RestaurantContact(); }
    public Map<String, OpeningHoursWindow> getOpeningHours() { return openingHours; }
    public void setOpeningHours(Map<String, OpeningHoursWindow> openingHours) { this.openingHours = openingHours != null ? openingHours : new HashMap<>(); }
    public List<String> getWeeklyHolidays() { return weeklyHolidays; }
    public void setWeeklyHolidays(List<String> weeklyHolidays) { this.weeklyHolidays = weeklyHolidays != null ? weeklyHolidays : new ArrayList<>(); }
    public List<String> getSpecialHolidayDates() { return specialHolidayDates; }
    public void setSpecialHolidayDates(List<String> specialHolidayDates) { this.specialHolidayDates = specialHolidayDates != null ? specialHolidayDates : new ArrayList<>(); }
    public DeliverySettings getDeliverySettings() { return deliverySettings; }
    public void setDeliverySettings(DeliverySettings deliverySettings) { this.deliverySettings = deliverySettings != null ? deliverySettings : new DeliverySettings(); }
    public OrderingOptions getOrderingOptions() { return orderingOptions; }
    public void setOrderingOptions(OrderingOptions orderingOptions) { this.orderingOptions = orderingOptions != null ? orderingOptions : new OrderingOptions(); }
    public RestaurantApprovalStatus getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(RestaurantApprovalStatus approvalStatus) { this.approvalStatus = approvalStatus; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public boolean isTemporarilyClosed() { return temporarilyClosed; }
    public void setTemporarilyClosed(boolean temporarilyClosed) { this.temporarilyClosed = temporarilyClosed; }
    public boolean isVegOnly() { return vegOnly; }
    public void setVegOnly(boolean vegOnly) { this.vegOnly = vegOnly; }
    public String getPriceTier() { return priceTier; }
    public void setPriceTier(String priceTier) { this.priceTier = priceTier; }
    public double getRating() { return rating; }
    public void setRating(double rating) { this.rating = rating; }
    public int getReviewCount() { return reviewCount; }
    public void setReviewCount(int reviewCount) { this.reviewCount = reviewCount; }
    public int getPopularityScore() { return popularityScore; }
    public void setPopularityScore(int popularityScore) { this.popularityScore = popularityScore; }
    public boolean isFeatured() { return featured; }
    public void setFeatured(boolean featured) { this.featured = featured; }
    public VendorType getVendorType() { return vendorType != null ? vendorType : VendorType.RESTAURANT; }
    public void setVendorType(VendorType vendorType) { this.vendorType = vendorType != null ? vendorType : VendorType.RESTAURANT; }
    public int getKitchenConcurrentCapacity() { return kitchenConcurrentCapacity > 0 ? kitchenConcurrentCapacity : 3; }
    public void setKitchenConcurrentCapacity(int kitchenConcurrentCapacity) { this.kitchenConcurrentCapacity = Math.max(1, kitchenConcurrentCapacity); }
    public int getKitchenBusyExtraMinutes() { return Math.max(0, kitchenBusyExtraMinutes); }
    public void setKitchenBusyExtraMinutes(int kitchenBusyExtraMinutes) { this.kitchenBusyExtraMinutes = Math.max(0, kitchenBusyExtraMinutes); }
    public String getWhatsappPhone() { return whatsappPhone; }
    public void setWhatsappPhone(String whatsappPhone) { this.whatsappPhone = whatsappPhone; }
    public String getMerchantUpiId() { return merchantUpiId; }
    public void setMerchantUpiId(String merchantUpiId) { this.merchantUpiId = merchantUpiId; }
    public String getTimezone() { return (timezone != null && !timezone.isBlank()) ? timezone : "Asia/Kolkata"; }
    public void setTimezone(String timezone) { this.timezone = (timezone != null && !timezone.isBlank()) ? timezone.trim() : "Asia/Kolkata"; }
    public boolean isGoogleBusinessSetupCompleted() { return googleBusinessSetupCompleted; }
    public void setGoogleBusinessSetupCompleted(boolean googleBusinessSetupCompleted) { this.googleBusinessSetupCompleted = googleBusinessSetupCompleted; }
    public long getGoogleBusinessSetupCompletedAt() { return googleBusinessSetupCompletedAt; }
    public void setGoogleBusinessSetupCompletedAt(long googleBusinessSetupCompletedAt) { this.googleBusinessSetupCompletedAt = googleBusinessSetupCompletedAt; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
