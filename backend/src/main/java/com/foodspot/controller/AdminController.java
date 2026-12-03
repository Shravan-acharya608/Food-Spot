package com.foodspot.controller;

import com.foodspot.dto.AdminApprovalRequest;
import com.foodspot.dto.AdminUserStatusRequest;
import com.foodspot.dto.ApiResponse;
import com.foodspot.model.*;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.AdminService;
import com.foodspot.service.AuditService;
import com.foodspot.service.ReviewService;
import com.foodspot.service.SupportService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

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

    @GetMapping("/users")
    public ApiResponse<List<UserProfile>> listUsers() {
        return ApiResponse.ok(adminService.listUsers(permissionGuard.currentUser()));
    }

    @PatchMapping("/users/{uid}/status")
    public ApiResponse<UserProfile> updateUserStatus(
            @PathVariable String uid,
            @Valid @RequestBody AdminUserStatusRequest req) {
        return ApiResponse.ok("User updated", adminService.updateUserStatusOrRoles(permissionGuard.currentUser(), uid, req));
    }

    @GetMapping("/restaurants")
    public ApiResponse<List<Restaurant>> listRestaurants() {
        return ApiResponse.ok(adminService.listAllRestaurants(permissionGuard.currentUser()));
    }

    @PatchMapping("/restaurants/{restaurantId}/approval")
    public ApiResponse<Restaurant> approveRestaurant(
            @PathVariable String restaurantId,
            @Valid @RequestBody AdminApprovalRequest req) {
        return ApiResponse.ok("Restaurant approval updated",
                adminService.updateRestaurantApproval(permissionGuard.currentUser(), restaurantId, req));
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
