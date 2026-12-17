package com.foodspot.controller;

import com.foodspot.config.AppProperties;
import com.foodspot.config.FirebaseConfig;
import com.foodspot.dto.AdminApprovalRequest;
import com.foodspot.dto.AdminPaymentModePasswordRequest;
import com.foodspot.dto.AdminPaymentModeToggleRequest;
import com.foodspot.dto.AdminUserStatusRequest;
import com.foodspot.dto.ApiResponse;
import com.foodspot.model.*;
import com.foodspot.repository.PlatformConfigRepository;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.AdminService;
import com.foodspot.service.AuditService;
import com.foodspot.service.PayoutSetupService;
import com.foodspot.service.ReviewService;
import com.foodspot.service.SupportService;
import com.foodspot.utility.PaymentModePolicy;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final SupportService supportService;
    private final AuditService auditService;
    private final ReviewService reviewService;
    private final PermissionGuard permissionGuard;
    private AppProperties properties;
    private FirebaseConfig firebaseConfig;
    private PayoutSetupService payoutSetupService;
    private PlatformConfigRepository platformConfigRepository;

    public AdminController(
            AdminService adminService,
            SupportService supportService,
            AuditService auditService,
            ReviewService reviewService,
            PermissionGuard permissionGuard) {
        this.adminService = adminService;
        this.supportService = supportService;
        this.auditService = auditService;
        this.reviewService = reviewService;
        this.permissionGuard = permissionGuard;
    }

    @Autowired(required = false)
    public void setConfigDependencies(
            AppProperties properties,
            FirebaseConfig firebaseConfig,
            PlatformConfigRepository platformConfigRepository) {
        this.properties = properties;
        this.firebaseConfig = firebaseConfig;
        this.platformConfigRepository = platformConfigRepository;
    }

    @GetMapping("/users")
    public ApiResponse<List<UserProfile>> listUsers() {
        List<UserProfile> users = adminService.listUsers(permissionGuard.currentUser());
        for (UserProfile profile : users) {
            if (com.foodspot.utility.UserRolePolicy.needsNormalization(profile.getRoles())) {
                profile.setRoles(com.foodspot.utility.UserRolePolicy.normalizeExclusive(profile.getRoles()));
            }
        }
        return ApiResponse.ok(users);
    }

    @PatchMapping("/users/{uid}/status")
    public ApiResponse<UserProfile> updateUserStatus(
            @PathVariable String uid,
            @Valid @RequestBody AdminUserStatusRequest req) {
        return ApiResponse.ok("User updated", adminService.updateUserStatusOrRoles(permissionGuard.currentUser(), uid, req));
    }

    @DeleteMapping("/users/{uid}")
    public ApiResponse<Void> deleteUser(
            @PathVariable String uid,
            @RequestParam(required = false) String reason) {
        adminService.deleteUserControlled(permissionGuard.currentUser(), uid, reason);
        return ApiResponse.ok("User account deleted", null);
    }

    @GetMapping("/restaurants")
    public ApiResponse<List<Restaurant>> listRestaurants() {
        return ApiResponse.ok(adminService.listAllRestaurants(permissionGuard.currentUser()));
    }

    @GetMapping("/restaurants/{restaurantId}")
    public ApiResponse<Map<String, Object>> inspectRestaurant(@PathVariable String restaurantId) {
        return ApiResponse.ok(adminService.getRestaurantInspectionDetails(permissionGuard.currentUser(), restaurantId));
    }

    @PatchMapping("/restaurants/{restaurantId}/approval")
    public ApiResponse<Restaurant> approveRestaurant(
            @PathVariable String restaurantId,
            @Valid @RequestBody AdminApprovalRequest req) {
        return ApiResponse.ok("Restaurant approval updated",
                adminService.updateRestaurantApproval(permissionGuard.currentUser(), restaurantId, req));
    }

    @PatchMapping("/restaurants/{restaurantId}/active")
    public ApiResponse<Restaurant> setRestaurantActiveState(
            @PathVariable String restaurantId,
            @RequestBody Map<String, Object> body) {
        boolean active = Boolean.TRUE.equals(body.get("active"));
        String reason = body.get("reason") != null ? String.valueOf(body.get("reason")) : null;
        return ApiResponse.ok(active ? "Restaurant reactivated" : "Restaurant deactivated",
                adminService.setRestaurantActiveState(permissionGuard.currentUser(), restaurantId, active, reason));
    }

    @Autowired(required = false)
    public void setPayoutSetupService(PayoutSetupService payoutSetupService) {
        this.payoutSetupService = payoutSetupService;
    }

    @PatchMapping("/restaurants/{restaurantId}/payout")
    public ApiResponse<Map<String, Object>> verifyRestaurantPayout(
            @PathVariable String restaurantId,
            @RequestBody Map<String, Object> body) {
        String razorpayAccountId = body.get("razorpayAccountId") != null ? String.valueOf(body.get("razorpayAccountId")) : null;
        Boolean directSettlementEnabled = body.get("directSettlementEnabled") instanceof Boolean b ? b : null;
        Double platformFeePercent = body.get("platformFeePercent") instanceof Number n ? n.doubleValue() : null;
        return ApiResponse.ok("Vendor direct payout settings updated",
                payoutSetupService.adminUpdatePayoutVerification(
                        permissionGuard.currentUser(),
                        restaurantId,
                        razorpayAccountId,
                        directSettlementEnabled,
                        platformFeePercent));
    }

    @DeleteMapping("/restaurants/{restaurantId}")
    public ApiResponse<Void> deleteRestaurant(
            @PathVariable String restaurantId,
            @RequestParam(required = false) String reason) {
        adminService.deleteRestaurantControlled(permissionGuard.currentUser(), restaurantId, reason);
        return ApiResponse.ok("Restaurant removed", null);
    }

    @GetMapping("/orders")
    public ApiResponse<List<Order>> listOrders() {
        return ApiResponse.ok(adminService.listAllOrders(permissionGuard.currentUser()));
    }

    @GetMapping("/payments")
    public ApiResponse<List<PaymentRecord>> listPayments() {
        return ApiResponse.ok(adminService.listAllPayments(permissionGuard.currentUser()));
    }

    @GetMapping("/refunds")
    public ApiResponse<List<RefundRecord>> listRefunds() {
        return ApiResponse.ok(adminService.listAllRefunds(permissionGuard.currentUser()));
    }

    @GetMapping("/support/tickets")
    public ApiResponse<List<SupportTicket>> listTickets() {
        return ApiResponse.ok(supportService.listAllTickets(permissionGuard.currentUser()));
    }

    @GetMapping("/analytics")
    public ApiResponse<Map<String, Object>> analytics() {
        return ApiResponse.ok(adminService.getPlatformAnalytics(permissionGuard.currentUser()));
    }

    @GetMapping("/readiness")
    public ApiResponse<Map<String, Object>> productionReadiness() {
        permissionGuard.requireAdmin(permissionGuard.currentUser());
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("firebaseAdminConfigured", firebaseConfig != null && firebaseConfig.isConfigured());
        status.put("rtdbSignalsConfigured", firebaseConfig != null && firebaseConfig.getDatabase() != null);
        status.put("razorpayConfigured", properties != null && properties.isRazorpayConfigured());
        status.put("razorpayWebhookConfigured", properties != null
                && properties.getRazorpayWebhookSecret() != null && !properties.getRazorpayWebhookSecret().isBlank());
        boolean runtimeDemo = PaymentModePolicy.isDemoModeEnabled(properties, platformConfigRepository);
        status.put("demoPaymentEnabled", runtimeDemo);
        status.put("effectivePaymentProvider", PaymentModePolicy.resolvePublicProvider(properties, platformConfigRepository));
        status.put("whatsappCloudApiConfigured", properties != null && properties.isWhatsappConfigured());
        status.put("whatsappBusinessNumberConfigured", properties != null && properties.isWhatsappBusinessNumberConfigured());
        status.put("whatsappWebhookVerified", properties != null
                && properties.getWhatsappVerifyToken() != null && !properties.getWhatsappVerifyToken().isBlank()
                && properties.getWhatsappAppSecret() != null && !properties.getWhatsappAppSecret().isBlank());
        status.put("qrHmacStrong", properties != null && properties.isQrSecretStrong());
        status.put("emailConfigured", properties != null && properties.isEmailProviderConfigured());
        return ApiResponse.ok(status);
    }

    @GetMapping("/audit-logs")
    public ApiResponse<List<AuditLog>> auditLogs(@RequestParam(defaultValue = "100") int limit) {
        permissionGuard.requireAdmin(permissionGuard.currentUser());
        return ApiResponse.ok(auditService.listRecent(Math.min(500, Math.max(1, limit))));
    }

    @GetMapping("/settings")
    public ApiResponse<PlatformSettings> getSettings() {
        permissionGuard.requireAdmin(permissionGuard.currentUser());
        return ApiResponse.ok(adminService.getSettings());
    }

    @PutMapping("/settings")
    public ApiResponse<PlatformSettings> saveSettings(@RequestBody PlatformSettings settings) {
        return ApiResponse.ok("Settings saved", adminService.saveSettings(permissionGuard.currentUser(), settings));
    }

    @GetMapping("/payment-mode")
    public ApiResponse<Map<String, Object>> getPaymentMode() {
        return ApiResponse.ok(adminService.getPaymentModeStatus(permissionGuard.currentUser()));
    }

    @PostMapping("/payment-mode/password")
    public ApiResponse<Map<String, Object>> setPaymentModePassword(@Valid @RequestBody AdminPaymentModePasswordRequest req) {
        return ApiResponse.ok("Payment mode password updated",
                adminService.setPaymentModePassword(permissionGuard.currentUser(), req));
    }

    @PostMapping("/payment-mode")
    public ApiResponse<Map<String, Object>> togglePaymentMode(@Valid @RequestBody AdminPaymentModeToggleRequest req) {
        Map<String, Object> status = adminService.togglePaymentMode(permissionGuard.currentUser(), req);
        String msg = Boolean.TRUE.equals(status.get("demoPaymentsEnabled"))
                ? "Admin Demo Payment Testing Mode activated"
                : "Live Production Payment Mode activated";
        return ApiResponse.ok(msg, status);
    }

    @PostMapping("/categories")
    public ApiResponse<PlatformCategory> saveCategory(@RequestBody PlatformCategory category) {
        return ApiResponse.ok("Category saved", adminService.saveCategory(permissionGuard.currentUser(), category));
    }

    @DeleteMapping("/categories/{categoryId}")
    public ApiResponse<Void> deleteCategory(@PathVariable String categoryId) {
        adminService.deleteCategory(permissionGuard.currentUser(), categoryId);
        return ApiResponse.ok("Category deleted", null);
    }

    @PatchMapping("/reviews/{reviewId}/moderation")
    public ApiResponse<Review> moderateReview(@PathVariable String reviewId, @RequestBody Map<String, String> body) {
        return ApiResponse.ok("Review moderation updated",
                reviewService.moderateReview(permissionGuard.currentUser(), reviewId, body.getOrDefault("status", "PUBLISHED")));
    }
}
