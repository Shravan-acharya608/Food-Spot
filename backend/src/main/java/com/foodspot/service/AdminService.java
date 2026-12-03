package com.foodspot.service;

import com.foodspot.dto.AdminApprovalRequest;
import com.foodspot.dto.AdminUserStatusRequest;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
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

    public List<UserProfile> listUsers(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return userRepository.findAll();
    }

    public UserProfile updateUserStatusOrRoles(AuthenticatedUser admin, String uid, AdminUserStatusRequest req) {
        permissionGuard.requireAdmin(admin);
        UserProfile target = userRepository.findByUid(uid)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        target.setAccountStatus(req.getAccountStatus());
        if (req.getRoles() != null && !req.getRoles().isEmpty()) {
            target.setRoles(req.getRoles());
        }
        target.setUpdatedAt(System.currentTimeMillis());
        userRepository.save(target);

        auditService.record(admin.getUid(), admin.getEmail(), "ADMIN_USER_UPDATE", "USER", uid,
                Map.of("status", req.getAccountStatus().name(), "reason", String.valueOf(req.getReason())));
        return target;
    }

    public List<Restaurant> listAllRestaurants(AuthenticatedUser admin) {
        permissionGuard.requireAdmin(admin);
        return restaurantRepository.findAll();
    }

    public Restaurant updateRestaurantApproval(AuthenticatedUser admin, String restaurantId, AdminApprovalRequest req) {
        permissionGuard.requireAdmin(admin);
        Restaurant r = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        r.setApprovalStatus(req.getApprovalStatus());
        if (req.getReason() != null) {
            r.setRejectionReason(req.getReason());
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
                        + (req.getReason() != null ? " (" + req.getReason() + ")" : ""),
                "RESTAURANT_APPROVAL", r.getId());

        auditService.record(admin.getUid(), admin.getEmail(), "RESTAURANT_APPROVAL", "RESTAURANT", restaurantId,
                Map.of("approvalStatus", req.getApprovalStatus().name()));
        return r;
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
        settings.setUpdatedAt(System.currentTimeMillis());
        PlatformSettings saved = platformConfigRepository.saveSettings(settings);
        auditService.record(admin.getUid(), admin.getEmail(), "PLATFORM_SETTINGS_UPDATED", "SETTINGS", "global", null);
        return saved;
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

        double gmv = orders.stream()
                .filter(o -> o.getStatus() != OrderStatus.CANCELLED && o.getStatus() != OrderStatus.REJECTED)
                .mapToDouble(Order::getTotal)
                .sum();

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("totalUsers", users.size());
        map.put("totalRestaurants", restaurants.size());
        map.put("pendingRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.PENDING_APPROVAL).count());
        map.put("approvedRestaurants", restaurants.stream().filter(r -> r.getApprovalStatus() == RestaurantApprovalStatus.APPROVED).count());
        map.put("totalOrders", orders.size());
        map.put("totalPayments", payments.size());
        map.put("grossMerchandiseValue", MoneyUtils.round(gmv));
        return map;
    }
}
