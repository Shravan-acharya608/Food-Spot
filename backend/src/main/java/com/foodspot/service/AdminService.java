package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.AdminApprovalRequest;
import com.foodspot.dto.AdminPaymentModePasswordRequest;
import com.foodspot.dto.AdminPaymentModeToggleRequest;
import com.foodspot.dto.AdminUserStatusRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import com.foodspot.utility.PaymentModePolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PlatformConfigRepository platformConfigRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final PermissionGuard permissionGuard;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private MenuRepository menuRepository;
    private TableRepository tableRepository;
    private PayoutSetupService payoutSetupService;
    private AppProperties appProperties;
    private com.foodspot.config.FirebaseConfig firebaseConfig;

    @Autowired(required = false)
    public void setFirebaseConfig(com.foodspot.config.FirebaseConfig firebaseConfig) {
        this.firebaseConfig = firebaseConfig;
    }

    public AdminService(
            UserRepository userRepository,
            RestaurantRepository restaurantRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            PlatformConfigRepository platformConfigRepository,
            NotificationService notificationService,
            AuditService auditService,
            PermissionGuard permissionGuard) {
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.platformConfigRepository = platformConfigRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.permissionGuard = permissionGuard;
    }

    @Autowired(required = false)
    public void setInspectionRepositories(MenuRepository menuRepository, TableRepository tableRepository) {
        this.menuRepository = menuRepository;
        this.tableRepository = tableRepository;
    }

    public List<UserProfile> listUsers(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return userRepository.findAll();
    }

    public UserProfile updateUserStatusOrRoles(AuthenticatedUser admin, String uid, AdminUserStatusRequest req) {
        permissionGuard.requireAdmin(admin);
        UserProfile target = userRepository.findByUid(uid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (admin.getUid().equals(uid) && req.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new BadRequestException("SELF_SUSPEND_BLOCKED", "Administrators cannot suspend or deactivate their own active account");
        }
        if (target.getRoles() != null && target.getRoles().contains(UserRole.PLATFORM_ADMIN) && req.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new ForbiddenException("Platform administrator accounts cannot be suspended.");
        }
        target.setAccountStatus(req.getAccountStatus());
        String cleanReason = req.getReason() != null && !req.getReason().isBlank() ? req.getReason().trim() : null;
        target.setSuspensionReason(req.getAccountStatus() == AccountStatus.ACTIVE ? null : cleanReason);
        if (req.getRoles() != null && !req.getRoles().isEmpty()) {
            if (req.getRoles().size() != 1) {
                throw new BadRequestException("SINGLE_ROLE_ONLY",
                        "One account can hold only one role: CUSTOMER, RESTAURANT_OWNER, KITCHEN_STAFF, RESTAURANT_MANAGER, or PLATFORM_ADMIN.");
            }
            UserRole targetRole = req.getRoles().get(0);
            if (admin.getUid().equals(uid) && targetRole != UserRole.PLATFORM_ADMIN) {
                throw new ForbiddenException("Administrators cannot remove their own PLATFORM_ADMIN role");
            }
            if (targetRole != UserRole.CUSTOMER && orderRepository != null && !orderRepository.findByCustomerUid(uid).isEmpty()) {
                throw new ConflictException("CUSTOMER_HISTORY_CONFLICT",
                        "Cannot convert an account with Customer order history into " + targetRole.name() + ". Create a separate account.");
            }
            target.setRoles(new java.util.ArrayList<>(java.util.List.of(targetRole)));
        }
        target.setUpdatedAt(System.currentTimeMillis());
        userRepository.save(target);

        boolean disabled = req.getAccountStatus() != AccountStatus.ACTIVE;
        syncFirebaseAuthDisabledState(uid, disabled);

        if (disabled && target.getRoles() != null && target.getRoles().contains(UserRole.RESTAURANT_OWNER)) {
            for (Restaurant rest : restaurantRepository.findByOwnerUid(uid)) {
                if (rest.isActive()) {
                    rest.setActive(false);
                    rest.setUpdatedAt(System.currentTimeMillis());
                    restaurantRepository.save(rest);
                }
            }
        }

        auditService.record(admin.getUid(), admin.getEmail(), "ADMIN_USER_UPDATE", "USER", uid,
                Map.of("status", req.getAccountStatus().name(), "reason", String.valueOf(cleanReason)));
        return target;
    }

    public void deleteUserControlled(AuthenticatedUser admin, String uid, String reason) {
        permissionGuard.requireAdmin(admin);
        UserProfile target = userRepository.findByUid(uid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (admin.getUid().equals(uid) || (target.getRoles() != null && target.getRoles().contains(UserRole.PLATFORM_ADMIN))) {
            throw new ForbiddenException("Administrator accounts cannot be removed.");
        }
        if (!restaurantRepository.findByOwnerUid(uid).isEmpty()) {
            throw new ConflictException("OWNER_HAS_RESTAURANTS",
                    "Remove this owner's restaurant listing first before deleting their account.");
        }
        boolean hasLivePaidOrders = orderRepository.findByCustomerUid(uid).stream()
                .anyMatch(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT
                        && !o.getStatus().isTerminal()
                        && (o.getPaymentStatus() == PaymentStatus.SUCCESS || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED));
        if (hasLivePaidOrders) {
            throw new ConflictException("ACTIVE_ORDERS_EXIST",
                    "Cannot delete an account with active paid orders in progress.");
        }
        userRepository.deleteByUid(uid);
        if (firebaseConfig != null && firebaseConfig.getFirebaseAuth() != null) {
            try {
                firebaseConfig.getFirebaseAuth().deleteUser(uid);
            } catch (Exception ignored) {
                // Local/test UID without a Firebase Auth user should still delete cleanly from repository.
            }
        }
        auditService.record(admin.getUid(), admin.getEmail(), "ADMIN_USER_DELETED", "USER", uid,
                Map.of("email", String.valueOf(target.getEmail()), "reason", reason != null ? reason : ""));
    }

    private void syncFirebaseAuthDisabledState(String uid, boolean disabled) {
        if (firebaseConfig == null || firebaseConfig.getFirebaseAuth() == null) {
            return;
        }
        try {
            com.google.firebase.auth.FirebaseAuth fa = firebaseConfig.getFirebaseAuth();
            fa.updateUser(new com.google.firebase.auth.UserRecord.UpdateRequest(uid).setDisabled(disabled));
            if (disabled) {
                fa.revokeRefreshTokens(uid);
            }
        } catch (Exception ignored) {
            // Synthetic/test UIDs without live Firebase Auth records shouldn't abort Firestore status updates.
        }
    }

    public List<Restaurant> listAllRestaurants(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return restaurantRepository.findAll();
    }

    public Map<String, Object> getRestaurantInspectionDetails(AuthenticatedUser admin, String restaurantId) {
        permissionGuard.requireAdmin(admin);
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        UserProfile owner = r.getOwnerUid() != null ? userRepository.findByUid(r.getOwnerUid()).orElse(null) : null;
        List<MenuCategory> categories = menuRepository != null ? menuRepository.findCategories(restaurantId) : List.of();
        List<MenuItem> items = menuRepository != null ? menuRepository.findItems(restaurantId) : List.of();
        List<RestaurantTable> tables = tableRepository != null ? tableRepository.findByRestaurantId(restaurantId) : List.of();

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("restaurant", r);
        detail.put("ownerProfile", owner);
        detail.put("categories", categories);
        detail.put("items", items);
        detail.put("tablesCount", tables.size());
        if (payoutSetupService != null) {
            detail.put("payoutConfig", payoutSetupService.getAdminPayoutView(restaurantId));
        }
        return detail;
    }

    @Autowired(required = false)
    public void setPayoutSetupService(PayoutSetupService payoutSetupService) {
        this.payoutSetupService = payoutSetupService;
    }

    @Autowired(required = false)
    public void setAppProperties(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public Restaurant updateRestaurantApproval(AuthenticatedUser admin, String restaurantId, AdminApprovalRequest req) {
        permissionGuard.requireAdmin(admin);
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));

        if (req.getApprovalStatus() == RestaurantApprovalStatus.APPROVED
                && r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED) {
            throw new ConflictException("DUPLICATE_APPROVAL", "This restaurant application has already been approved.");
        }
        if ((req.getApprovalStatus() == RestaurantApprovalStatus.REJECTED || req.getApprovalStatus() == RestaurantApprovalStatus.SUSPENDED)
                && (req.getReason() == null || req.getReason().isBlank())) {
            throw new BadRequestException("REASON_REQUIRED", "Please provide a clear reason when rejecting or suspending a restaurant.");
        }

        r.setApprovalStatus(req.getApprovalStatus());
        if (req.getReason() != null) {
            r.setRejectionReason(req.getReason().trim());
        } else if (req.getApprovalStatus() == RestaurantApprovalStatus.APPROVED) {
            r.setRejectionReason(null);
        }
        if (req.getFeatured() != null) {
            r.setFeatured(req.getFeatured());
        }
        r.setActive(req.getApprovalStatus() == RestaurantApprovalStatus.APPROVED);
        r.setUpdatedAt(System.currentTimeMillis());
        restaurantRepository.save(r);

        notificationService.notifyUser(r.getOwnerUid(),
                "Restaurant " + r.getName() + ": " + req.getApprovalStatus().name(),
                req.getApprovalStatus() == RestaurantApprovalStatus.APPROVED
                        ? "Congratulations! Your restaurant is approved and live on FoodSpot."
                        : "Your restaurant status changed to " + req.getApprovalStatus().name()
                        + (req.getReason() != null ? " (" + req.getReason().trim() + ")" : ""),
                "RESTAURANT_APPROVAL", r.getId());

        auditService.record(admin.getUid(), admin.getEmail(), "RESTAURANT_APPROVAL", "RESTAURANT", restaurantId,
                Map.of("approvalStatus", req.getApprovalStatus().name(), "reason", r.getRejectionReason() != null ? r.getRejectionReason() : ""));
        return r;
    }

    public Restaurant setRestaurantActiveState(AuthenticatedUser admin, String restaurantId, boolean active, String reason) {
        permissionGuard.requireAdmin(admin);
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (active && r.getApprovalStatus() != RestaurantApprovalStatus.APPROVED) {
            throw new BadRequestException("NOT_APPROVED", "Approve the restaurant application before reactivating it");
        }
        r.setActive(active);
        if (!active && reason != null && !reason.isBlank()) {
            r.setRejectionReason(reason.trim());
        }
        r.setUpdatedAt(System.currentTimeMillis());
        restaurantRepository.save(r);

        notificationService.notifyUser(r.getOwnerUid(),
                "Restaurant " + r.getName() + (active ? " Reactivated" : " Deactivated"),
                active ? "Your restaurant has been reactivated by platform administration."
                        : "Your restaurant was temporarily deactivated by platform administration."
                        + (reason != null && !reason.isBlank() ? " Reason: " + reason.trim() : ""),
                "RESTAURANT_ACTIVE_STATE", r.getId());
        auditService.record(admin.getUid(), admin.getEmail(),
                active ? "RESTAURANT_REACTIVATED" : "RESTAURANT_DEACTIVATED", "RESTAURANT", restaurantId,
                Map.of("active", active));
        return r;
    }

    public void deleteRestaurantControlled(AuthenticatedUser admin, String restaurantId, String reason) {
        permissionGuard.requireAdmin(admin);
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        boolean hasLiveActiveOrders = orderRepository.findByRestaurantId(restaurantId).stream()
                .anyMatch(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT
                        && !o.getStatus().isTerminal()
                        && (o.getPaymentStatus() == PaymentStatus.SUCCESS || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED));
        if (hasLiveActiveOrders) {
            throw new ConflictException("ACTIVE_ORDERS_EXIST",
                    "Cannot remove restaurant while paid orders are still in progress. Suspend/deactivate it until active orders complete.");
        }
        restaurantRepository.delete(restaurantId);
        notificationService.notifyUser(r.getOwnerUid(),
                "Restaurant Removed: " + r.getName(),
                "Your restaurant listing was removed by platform administration."
                        + (reason != null && !reason.isBlank() ? " Reason: " + reason.trim() : ""),
                "RESTAURANT_REMOVED", restaurantId);
        auditService.record(admin.getUid(), admin.getEmail(), "RESTAURANT_DELETED", "RESTAURANT", restaurantId,
                Map.of("name", r.getName(), "reason", reason != null ? reason : ""));
    }

    public List<Order> listAllOrders(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return orderRepository.findAll();
    }

    public List<PaymentRecord> listAllPayments(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return paymentRepository.findAllPayments();
    }

    public List<RefundRecord> listAllRefunds(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return paymentRepository.findAllRefunds();
    }

    public PlatformSettings getSettings() {
        return platformConfigRepository.getSettings().orElseGet(PlatformSettings::new);
    }

    public PlatformSettings saveSettings(AuthenticatedUser admin, PlatformSettings settings) {
        permissionGuard.requireAdmin(admin);
        PlatformSettings existing = platformConfigRepository.getSettings().orElse(null);
        // Never allow generic settings PUT to bypass the password-gated payment mode endpoint
        if (existing != null) {
            settings.setDemoPaymentsEnabled(existing.isDemoPaymentsEnabled());
            settings.setPaymentTogglePasswordHash(existing.getPaymentTogglePasswordHash());
            settings.setPaymentModeUpdatedByUid(existing.getPaymentModeUpdatedByUid());
            settings.setPaymentModeUpdatedAt(existing.getPaymentModeUpdatedAt());
        } else {
            settings.setDemoPaymentsEnabled(false);
            settings.setPaymentTogglePasswordHash(null);
        }
        settings.setUpdatedAt(System.currentTimeMillis());
        PlatformSettings saved = platformConfigRepository.saveSettings(settings);
        auditService.record(admin.getUid(), admin.getEmail(), "PLATFORM_SETTINGS_UPDATED", "SETTINGS", "global", null);
        return saved;
    }

    public Map<String, Object> getPaymentModeStatus(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        PlatformSettings settings = getSettings();
        return buildPaymentModeStatusMap(settings);
    }

    /**
     * Allows a Platform Admin to set or rotate the secret password protecting the payment mode toggle.
     */
    public Map<String, Object> setPaymentModePassword(AuthenticatedUser admin, AdminPaymentModePasswordRequest req) {
        permissionGuard.requireAdmin(admin);
        String nextRaw = req.getNewPassword() != null ? req.getNewPassword().trim() : "";
        if (nextRaw.length() < 8) {
            throw new BadRequestException("WEAK_PASSWORD", "Payment mode password must be at least 8 characters long.");
        }

        PlatformSettings settings = getSettings();
        String existingHash = settings.getPaymentTogglePasswordHash();
        if (existingHash != null && !existingHash.isBlank()) {
            String currentRaw = req.getCurrentPassword() != null ? req.getCurrentPassword().trim() : "";
            if (currentRaw.isEmpty() || !passwordEncoder.matches(currentRaw, existingHash)) {
                throw new ForbiddenException("Current payment mode password is invalid.");
            }
        }

        long now = System.currentTimeMillis();
        settings.setPaymentTogglePasswordHash(passwordEncoder.encode(nextRaw));
        settings.setUpdatedAt(now);
        platformConfigRepository.saveSettings(settings);

        auditService.record(admin.getUid(), admin.getEmail(), "ADMIN_PAYMENT_PASSWORD_UPDATED", "SETTINGS", "global",
                Map.of("rotated", existingHash != null && !existingHash.isBlank()));
        return buildPaymentModeStatusMap(settings);
    }

    /**
     * Toggles the payment gateway between Live Razorpay and Admin Testing Demo Mode after verifying password.
     */
    public Map<String, Object> togglePaymentMode(AuthenticatedUser admin, AdminPaymentModeToggleRequest req) {
        permissionGuard.requireAdmin(admin);
        PlatformSettings settings = getSettings();
        String existingHash = settings.getPaymentTogglePasswordHash();
        if (existingHash == null || existingHash.isBlank()) {
            throw new BadRequestException("PAYMENT_PASSWORD_NOT_SET",
                    "Set your Admin Payment Mode Password first before switching payment mode.");
        }
        String supplied = req.getPassword() != null ? req.getPassword().trim() : "";
        if (supplied.isEmpty() || !passwordEncoder.matches(supplied, existingHash)) {
            throw new ForbiddenException("Invalid Admin Payment Mode Password.");
        }

        boolean nextDemo = Boolean.TRUE.equals(req.getDemoPaymentsEnabled());
        long now = System.currentTimeMillis();
        settings.setDemoPaymentsEnabled(nextDemo);
        settings.setPaymentModeUpdatedByUid(admin.getUid());
        settings.setPaymentModeUpdatedAt(now);
        settings.setUpdatedAt(now);
        platformConfigRepository.saveSettings(settings);

        auditService.record(admin.getUid(), admin.getEmail(),
                nextDemo ? "PAYMENT_MODE_DEMO_ENABLED" : "PAYMENT_MODE_PRODUCTION_ENABLED",
                "SETTINGS", "global",
                Map.of("demoPaymentsEnabled", nextDemo));
        return buildPaymentModeStatusMap(settings);
    }

    private Map<String, Object> buildPaymentModeStatusMap(PlatformSettings settings) {
        boolean rzpConfigured = appProperties != null && appProperties.isRazorpayConfigured();
        boolean webhookConfigured = appProperties != null
                && appProperties.getRazorpayWebhookSecret() != null
                && !appProperties.getRazorpayWebhookSecret().isBlank();
        boolean hasPassword = settings.getPaymentTogglePasswordHash() != null
                && !settings.getPaymentTogglePasswordHash().isBlank();
        String provider = settings.isDemoPaymentsEnabled()
                ? "DEMO_SANDBOX"
                : (rzpConfigured ? "RAZORPAY" : "UNCONFIGURED");

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("demoPaymentsEnabled", settings.isDemoPaymentsEnabled());
        map.put("effectiveProvider", provider);
        map.put("razorpayConfigured", rzpConfigured);
        map.put("razorpayWebhookConfigured", webhookConfigured);
        map.put("paymentTogglePasswordConfigured", hasPassword);
        map.put("paymentModeUpdatedByUid", settings.getPaymentModeUpdatedByUid() != null ? settings.getPaymentModeUpdatedByUid() : "");
        map.put("paymentModeUpdatedAt", settings.getPaymentModeUpdatedAt());
        return map;
    }

    public List<PlatformCategory> listCategories() {
        return platformConfigRepository.findCategories();
    }

    public PlatformCategory saveCategory(AuthenticatedUser admin, PlatformCategory category) {
        permissionGuard.requireAdmin(admin);
        if (category.getId() == null || category.getId().isBlank()) {
            category.setId(IdGenerator.shortId("pcat"));
        }
        return platformConfigRepository.saveCategory(category);
    }

    public void deleteCategory(AuthenticatedUser admin, String categoryId) {
        permissionGuard.requireAdmin(admin);
        platformConfigRepository.deleteCategory(categoryId);
    }

    public Map<String, Object> getPlatformAnalytics(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        List<UserProfile> users = userRepository.findAll();
        List<Restaurant> restaurants = restaurantRepository.findAll();
        List<Order> orders = orderRepository.findAll();
        List<PaymentRecord> payments = paymentRepository.findAllPayments();

        List<Order> confirmedOrders = orders.stream()
                .filter(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT)
                .filter(o -> o.getPaymentStatus() == PaymentStatus.SUCCESS || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED)
                .toList();
        double gmv = confirmedOrders.stream()
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED && o.getStatus() != OrderStatus.REJECTED)
                .mapToDouble(Order::getTotal)
                .sum();

        long activeOwners = users.stream()
                .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE && u.getRoles().contains(UserRole.RESTAURANT_OWNER))
                .count();
        long registeredCustomers = users.stream()
                .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE
                        && u.getRoles().contains(UserRole.CUSTOMER)
                        && !u.getRoles().contains(UserRole.RESTAURANT_OWNER)
                        && !u.getRoles().contains(UserRole.PLATFORM_ADMIN)
                        && !u.getRoles().contains(UserRole.KITCHEN_STAFF))
                .count();
        long suspendedUsers = users.stream()
                .filter(u -> u.getAccountStatus() != AccountStatus.ACTIVE)
                .count();
        long verifiedPayments = payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.SUCCESS || p.getStatus() == PaymentStatus.PARTIALLY_REFUNDED)
                .count();

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("totalUsers", users.size());
        map.put("registeredCustomers", registeredCustomers);
        map.put("suspendedUsers", suspendedUsers);
        map.put("activeOwners", activeOwners);
        map.put("totalRestaurants", restaurants.size());
        map.put("pendingRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.PENDING_APPROVAL).count());
        map.put("approvedRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED).count());
        map.put("activeApprovedRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED && r.isActive()).count());
        map.put("rejectedRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.REJECTED).count());
        map.put("suspendedRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.SUSPENDED).count());
        map.put("totalOrders", confirmedOrders.size());
        map.put("totalPayments", verifiedPayments);
        map.put("grossMerchandiseValue", MoneyUtils.round(gmv));
        return map;
    }
}
