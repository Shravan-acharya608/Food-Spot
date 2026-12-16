package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.PayoutSetupRequest;
import com.foodspot.dto.UpiLookupRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.Restaurant;
import com.foodspot.model.RestaurantPayoutConfig;
import com.foodspot.model.StaffPermission;
import com.foodspot.model.UserRole;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.MoneyUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
public class PayoutSetupService {

    private static final String IFSC_REGEX = "^[A-Z]{4}0[A-Z0-9]{6}$";
    private static final String UPI_REGEX = "^[A-Za-z0-9._-]{2,64}@[A-Za-z0-9.-]{2,64}$";

    private final RestaurantRepository restaurantRepository;
    private final PermissionGuard permissionGuard;
    private final RazorpayGatewayClient razorpayGatewayClient;
    private final AuditService auditService;
    private final AppProperties properties;

    public PayoutSetupService(
            RestaurantRepository restaurantRepository,
            PermissionGuard permissionGuard,
            RazorpayGatewayClient razorpayGatewayClient,
            AuditService auditService,
            AppProperties properties) {
        this.restaurantRepository = restaurantRepository;
        this.permissionGuard = permissionGuard;
        this.razorpayGatewayClient = razorpayGatewayClient;
        this.auditService = auditService;
        this.properties = properties;
    }

    public Map<String, Object> getOwnerPayoutView(AuthenticatedUser user, String restaurantId) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        RestaurantPayoutConfig cfg = restaurantRepository.findPayoutConfig(restaurantId).orElseGet(() -> defaultConfig(r));
        return toSanitizedMap(cfg, r);
    }

    public Map<String, Object> getAdminPayoutView(String restaurantId) {
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        RestaurantPayoutConfig cfg = restaurantRepository.findPayoutConfig(restaurantId).orElseGet(() -> defaultConfig(r));
        return toSanitizedMap(cfg, r);
    }

    public Map<String, Object> saveOwnerPayoutSetup(AuthenticatedUser user, String restaurantId, PayoutSetupRequest req) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        RestaurantPayoutConfig cfg = restaurantRepository.findPayoutConfig(restaurantId).orElseGet(() -> defaultConfig(r));

        String holder = req.getAccountHolderName().trim();
        String ifsc = req.getIfscCode().trim().toUpperCase(Locale.ROOT);
        if (!ifsc.matches(IFSC_REGEX)) {
            throw new BadRequestException("INVALID_IFSC", "Enter a valid 11-character Indian IFSC code (e.g. HDFC0001234)");
        }

        String rawAcct = req.getBankAccountNumber() != null ? req.getBankAccountNumber().replaceAll("\\s+", "") : "";
        if (!rawAcct.isEmpty()) {
            if (!rawAcct.matches("^\\d{9,18}$")) {
                throw new BadRequestException("INVALID_BANK_ACCOUNT", "Bank account number must contain 9 to 18 digits");
            }
            cfg.setBankAccountNumber(rawAcct);
            cfg.setBankAccountLast4(rawAcct.substring(rawAcct.length() - 4));
        } else if (cfg.getBankAccountLast4() == null || cfg.getBankAccountLast4().isBlank()) {
            throw new BadRequestException("BANK_ACCOUNT_REQUIRED", "Bank account number is required for payout setup");
        }

        String upi = req.getUpiVpa() != null ? req.getUpiVpa().trim() : "";
        if (!upi.isEmpty() && !upi.matches(UPI_REGEX)) {
            throw new BadRequestException("INVALID_UPI", "Enter a valid UPI ID such as owner@okicici");
        }

        String rzpAcc = req.getRazorpayAccountId() != null ? req.getRazorpayAccountId().trim() : "";
        if (!rzpAcc.isEmpty() && !rzpAcc.matches("^acc_[A-Za-z0-9]{6,32}$")) {
            throw new BadRequestException("INVALID_ROUTE_ACCOUNT", "Razorpay Linked Account ID must look like acc_XXXXXXXX");
        }

        cfg.setRestaurantId(r.getId());
        cfg.setOwnerUid(r.getOwnerUid());
        cfg.setAccountHolderName(holder);
        cfg.setIfscCode(ifsc);
        cfg.setUpiVpa(upi.isEmpty() ? null : upi);
        if (req.getBusinessType() != null && !req.getBusinessType().isBlank()) {
            cfg.setBusinessType(req.getBusinessType().trim().toLowerCase(Locale.ROOT));
        }
        if (!rzpAcc.isEmpty()) {
            cfg.setRazorpayAccountId(rzpAcc);
            cfg.setDirectSettlementEnabled(true);
            cfg.setPayoutStatus("ROUTE_ACTIVE");
        } else {
            cfg.setPayoutStatus(cfg.getRazorpayAccountId() != null && !cfg.getRazorpayAccountId().isBlank() && cfg.isDirectSettlementEnabled()
                    ? "ROUTE_ACTIVE" : "BANK_DETAILS_SAVED");
        }
        cfg.setUpdatedAt(System.currentTimeMillis());

        restaurantRepository.savePayoutConfig(r.getId(), cfg);

        if (!upi.isEmpty() && !upi.equals(r.getMerchantUpiId())) {
            r.setMerchantUpiId(upi);
            r.setUpdatedAt(System.currentTimeMillis());
            restaurantRepository.save(r);
        }

        auditService.record(user.getUid(), user.getEmail(), "OWNER_PAYOUT_SETUP_SAVED", "RESTAURANT", r.getId(),
                Map.of("ifscCode", ifsc, "bankLast4", cfg.getBankAccountLast4(), "status", cfg.getPayoutStatus()));
        return toSanitizedMap(cfg, r);
    }

    public Map<String, Object> registerRazorpayRouteAccount(AuthenticatedUser user, String restaurantId) {
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        RestaurantPayoutConfig cfg = restaurantRepository.findPayoutConfig(restaurantId)
                .orElseThrow(() -> new BadRequestException("PAYOUT_DETAILS_MISSING", "Save your Bank Account Number & IFSC first"));

        if (cfg.getBankAccountNumber() == null || cfg.getIfscCode() == null) {
            throw new BadRequestException("PAYOUT_DETAILS_MISSING", "Save your Bank Account Number & IFSC before linking Razorpay Route");
        }
        String accountId = razorpayGatewayClient.createRouteLinkedAccount(r, cfg, user.getProfile());
        cfg.setRazorpayAccountId(accountId);
        cfg.setDirectSettlementEnabled(true);
        cfg.setPayoutStatus("ROUTE_ACTIVE");
        cfg.setUpdatedAt(System.currentTimeMillis());
        restaurantRepository.savePayoutConfig(r.getId(), cfg);

        auditService.record(user.getUid(), user.getEmail(), "RAZORPAY_ROUTE_ACCOUNT_CREATED", "RESTAURANT", r.getId(),
                Map.of("razorpayAccountId", accountId));
        return toSanitizedMap(cfg, r);
    }

    public Map<String, Object> adminUpdatePayoutVerification(
            AuthenticatedUser admin,
            String restaurantId,
            String razorpayAccountId,
            Boolean directSettlementEnabled,
            Double platformFeePercent) {
        if (!admin.isAdmin()) {
            throw new ForbiddenException("Platform Admin privilege required");
        }
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        RestaurantPayoutConfig cfg = restaurantRepository.findPayoutConfig(restaurantId).orElseGet(() -> defaultConfig(r));

        if (razorpayAccountId != null) {
            String trimmed = razorpayAccountId.trim();
            if (!trimmed.isEmpty() && !trimmed.matches("^acc_[A-Za-z0-9]{6,32}$")) {
                throw new BadRequestException("INVALID_ROUTE_ACCOUNT", "Linked Account ID must start with acc_ (from Razorpay Route)");
            }
            cfg.setRazorpayAccountId(trimmed.isEmpty() ? null : trimmed);
        }
        if (platformFeePercent != null) {
            if (platformFeePercent < 0.0 || platformFeePercent > 30.0) {
                throw new BadRequestException("INVALID_PLATFORM_FEE", "Platform fee must be between 0% and 30%");
            }
            cfg.setPlatformFeePercent(MoneyUtils.round(platformFeePercent));
        }
        if (directSettlementEnabled != null) {
            if (directSettlementEnabled && (cfg.getRazorpayAccountId() == null || cfg.getRazorpayAccountId().isBlank())) {
                throw new BadRequestException("LINKED_ACCOUNT_REQUIRED", "Provide a Razorpay Linked Account ID (acc_...) before enabling direct settlement");
            }
            cfg.setDirectSettlementEnabled(directSettlementEnabled);
        }

        cfg.setPayoutStatus(cfg.isDirectSettlementEnabled() && cfg.getRazorpayAccountId() != null
                ? "ROUTE_ACTIVE"
                : (cfg.getBankAccountLast4() != null ? "BANK_DETAILS_SAVED" : "NOT_CONFIGURED"));
        cfg.setVerifiedByAdminUid(admin.getUid());
        cfg.setVerifiedAt(System.currentTimeMillis());
        cfg.setUpdatedAt(System.currentTimeMillis());
        restaurantRepository.savePayoutConfig(r.getId(), cfg);

        auditService.record(admin.getUid(), admin.getEmail(), "ADMIN_PAYOUT_CONFIG_UPDATED", "RESTAURANT", r.getId(),
                Map.of("directSettlementEnabled", cfg.isDirectSettlementEnabled(),
                        "razorpayAccountId", cfg.getRazorpayAccountId() != null ? cfg.getRazorpayAccountId() : "",
                        "platformFeePercent", cfg.getPlatformFeePercent()));
        return toSanitizedMap(cfg, r);
    }

    public Map<String, Object> lookupUpiByMobile(AuthenticatedUser user, String restaurantId, UpiLookupRequest req) {
        if (restaurantId != null && !restaurantId.isBlank()) {
            permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        } else if (user.hasRole(UserRole.KITCHEN_STAFF)) {
            throw new ForbiddenException("Kitchen Staff cannot manage restaurant payout settings");
        }

        String mobile = normalizeIndianMobile(req.getMobileNumber());
        String app = req.getPreferredApp() != null ? req.getPreferredApp().trim().toUpperCase(Locale.ROOT) : "AUTO";
        List<Map<String, String>> candidates = buildUpiCandidates(mobile, app);

        boolean gatewayConfigured = properties.isRazorpayConfigured();
        boolean verified = false;
        String resolvedVpa = candidates.get(0).get("vpa");
        String resolvedLabel = candidates.get(0).get("appLabel");
        String customerName = "";

        if (gatewayConfigured) {
            for (Map<String, String> c : candidates) {
                Optional<RazorpayGatewayClient.VpaValidationResult> resOpt = razorpayGatewayClient.validateUpiVpa(c.get("vpa"));
                if (resOpt.isPresent() && resOpt.get().verified()) {
                    verified = true;
                    resolvedVpa = resOpt.get().vpa();
                    resolvedLabel = c.get("appLabel");
                    customerName = resOpt.get().customerName() != null ? resOpt.get().customerName() : "";
                    break;
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mobileNumber", mobile);
        out.put("preferredApp", app);
        out.put("verified", verified);
        out.put("gatewayQueried", gatewayConfigured);
        out.put("resolvedVpa", resolvedVpa);
        out.put("appLabel", resolvedLabel);
        out.put("customerName", customerName);
        out.put("source", verified ? "RAZORPAY_NPCI_VPA_LOOKUP" : "CANDIDATE_HANDLES_ONLY");
        out.put("candidates", candidates);
        out.put("note", verified
                ? "Verified via Razorpay NPCI directory for " + resolvedLabel + "."
                : (gatewayConfigured
                        ? "Razorpay VPA directory did not confirm a match automatically. Select your active UPI handle below."
                        : "Live NPCI/Razorpay VPA verification requires configured Razorpay API keys. Tap your active UPI app handle below to pre-fill."));
        return out;
    }

    private String normalizeIndianMobile(String raw) {
        String digits = raw != null ? raw.replaceAll("[^0-9]", "") : "";
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!digits.matches("^[6-9]\\d{9}$")) {
            throw new BadRequestException("INVALID_MOBILE",
                    "Enter a valid 10-digit Indian mobile number (starting with 6-9)");
        }
        return digits;
    }

    private List<Map<String, String>> buildUpiCandidates(String mobile, String app) {
        Map<String, List<Map<String, String>>> pools = new LinkedHashMap<>();
        pools.put("PHONEPE", List.of(
                Map.of("vpa", mobile + "@ybl", "appLabel", "PhonePe (@ybl)"),
                Map.of("vpa", mobile + "@ibl", "appLabel", "PhonePe (@ibl)"),
                Map.of("vpa", mobile + "@axl", "appLabel", "PhonePe (@axl)")
        ));
        pools.put("GPAY", List.of(
                Map.of("vpa", mobile + "@okicici", "appLabel", "Google Pay (@okicici)"),
                Map.of("vpa", mobile + "@oksbi", "appLabel", "Google Pay (@oksbi)"),
                Map.of("vpa", mobile + "@okhdfcbank", "appLabel", "Google Pay (@okhdfcbank)"),
                Map.of("vpa", mobile + "@okaxis", "appLabel", "Google Pay (@okaxis)")
        ));
        pools.put("PAYTM", List.of(
                Map.of("vpa", mobile + "@ptsbi", "appLabel", "Paytm (@ptsbi)"),
                Map.of("vpa", mobile + "@pthdfc", "appLabel", "Paytm (@pthdfc)"),
                Map.of("vpa", mobile + "@ptaxis", "appLabel", "Paytm (@ptaxis)"),
                Map.of("vpa", mobile + "@ptyes", "appLabel", "Paytm (@ptyes)"),
                Map.of("vpa", mobile + "@paytm", "appLabel", "Paytm (@paytm)")
        ));
        pools.put("BHIM", List.of(
                Map.of("vpa", mobile + "@upi", "appLabel", "BHIM / NPCI Number (@upi)")
        ));

        List<Map<String, String>> ordered = new ArrayList<>();
        if (pools.containsKey(app)) {
            ordered.addAll(pools.get(app));
        } else {
            ordered.addAll(pools.get("BHIM"));
            ordered.addAll(pools.get("PHONEPE"));
            ordered.addAll(pools.get("GPAY"));
            ordered.addAll(pools.get("PAYTM"));
        }
        return ordered;
    }

    private RestaurantPayoutConfig defaultConfig(Restaurant r) {
        RestaurantPayoutConfig cfg = new RestaurantPayoutConfig();
        cfg.setRestaurantId(r.getId());
        cfg.setOwnerUid(r.getOwnerUid());
        cfg.setUpiVpa(r.getMerchantUpiId());
        cfg.setPayoutStatus("NOT_CONFIGURED");
        return cfg;
    }

    public Map<String, Object> toSanitizedMap(RestaurantPayoutConfig cfg, Restaurant r) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("restaurantId", cfg.getRestaurantId() != null ? cfg.getRestaurantId() : (r != null ? r.getId() : ""));
        map.put("accountHolderName", cfg.getAccountHolderName() != null ? cfg.getAccountHolderName() : "");
        map.put("maskedAccountNumber", cfg.getBankAccountLast4() != null && !cfg.getBankAccountLast4().isBlank()
                ? "•••• " + cfg.getBankAccountLast4() : "");
        map.put("bankAccountLast4", cfg.getBankAccountLast4() != null ? cfg.getBankAccountLast4() : "");
        map.put("ifscCode", cfg.getIfscCode() != null ? cfg.getIfscCode() : "");
        map.put("upiVpa", cfg.getUpiVpa() != null ? cfg.getUpiVpa() : (r != null && r.getMerchantUpiId() != null ? r.getMerchantUpiId() : ""));
        map.put("businessType", cfg.getBusinessType() != null ? cfg.getBusinessType() : "proprietorship");
        map.put("razorpayAccountId", cfg.getRazorpayAccountId() != null ? cfg.getRazorpayAccountId() : "");
        map.put("directSettlementEnabled", cfg.isDirectSettlementEnabled());
        map.put("platformFeePercent", cfg.getPlatformFeePercent());
        map.put("payoutStatus", cfg.getPayoutStatus() != null ? cfg.getPayoutStatus() : "NOT_CONFIGURED");
        map.put("routeGatewayConfigured", properties.isRazorpayConfigured());
        map.put("updatedAt", cfg.getUpdatedAt());
        return map;
    }
}
