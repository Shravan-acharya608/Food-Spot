package com.foodspot.utility;

import com.foodspot.config.AppProperties;
import com.foodspot.model.PlatformSettings;
import com.foodspot.repository.PlatformConfigRepository;

import java.util.Optional;

/**
 * Authoritative runtime payment mode resolver shared across configuration, order validation,
 * payment initiation/verification, and WhatsApp booking services.
 */
public final class PaymentModePolicy {

    private PaymentModePolicy() {}

    /**
     * Resolves whether Admin-activated Demo/Sandbox payment mode is currently active.
     * In Spring runtime (when PlatformConfigRepository is wired), demo mode starts OFF
     * and activates only when explicitly toggled ON via Admin password authentication.
     */
    public static boolean isDemoModeEnabled(AppProperties properties, PlatformConfigRepository configRepository) {
        if (configRepository == null) {
            return properties != null && properties.isDemoPaymentEnabled();
        }
        try {
            Optional<PlatformSettings> opt = configRepository.getSettings();
            return opt.map(PlatformSettings::isDemoPaymentsEnabled).orElse(false);
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Resolves the active payment provider identifier advertised to checkout and verified server-side.
     */
    public static String resolvePublicProvider(AppProperties properties, PlatformConfigRepository configRepository) {
        if (isDemoModeEnabled(properties, configRepository)) {
            return "DEMO_SANDBOX";
        }
        return (properties != null && properties.isRazorpayConfigured()) ? "RAZORPAY" : "UNCONFIGURED";
    }
}
