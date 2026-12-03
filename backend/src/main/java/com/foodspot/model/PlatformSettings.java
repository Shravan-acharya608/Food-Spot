package com.foodspot.model;

import java.util.ArrayList;
import java.util.List;

public class PlatformSettings {
    private String id = "global";
    private double taxRatePercent = 5.0;
    private double defaultDeliveryFee = 35.0;
    private double defaultPackagingFee = 15.0;
    private boolean demoPaymentsEnabled = true;
    private boolean maintenanceMode = false;
    private List<String> featuredCuisines = new ArrayList<>(List.of("North Indian", "South Indian", "Italian", "Chinese", "Biryani", "Burgers", "Healthy", "Desserts"));
    private long updatedAt;

    public PlatformSettings() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public double getTaxRatePercent() { return taxRatePercent; }
    public void setTaxRatePercent(double taxRatePercent) { this.taxRatePercent = taxRatePercent; }
    public double getDefaultDeliveryFee() { return defaultDeliveryFee; }
    public void setDefaultDeliveryFee(double defaultDeliveryFee) { this.defaultDeliveryFee = defaultDeliveryFee; }
    public double getDefaultPackagingFee() { return defaultPackagingFee; }
    public void setDefaultPackagingFee(double defaultPackagingFee) { this.defaultPackagingFee = defaultPackagingFee; }
    public boolean isDemoPaymentsEnabled() { return demoPaymentsEnabled; }
    public void setDemoPaymentsEnabled(boolean demoPaymentsEnabled) { this.demoPaymentsEnabled = demoPaymentsEnabled; }
    public boolean isMaintenanceMode() { return maintenanceMode; }
    public void setMaintenanceMode(boolean maintenanceMode) { this.maintenanceMode = maintenanceMode; }
    public List<String> getFeaturedCuisines() { return featuredCuisines; }
    public void setFeaturedCuisines(List<String> featuredCuisines) { this.featuredCuisines = featuredCuisines != null ? featuredCuisines : new ArrayList<>(); }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
