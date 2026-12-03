package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.AddressRequest;
import com.foodspot.dto.ProfileUpdateRequest;
import com.foodspot.dto.RoleUpgradeRequest;
import com.foodspot.model.UserAddress;
import com.foodspot.model.UserProfile;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/me")
public class AuthProfileController {

    private final UserService userService;
    private final PermissionGuard permissionGuard;

    public AuthProfileController(UserService userService, PermissionGuard permissionGuard) {
        this.userService = userService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> me() {
        AuthenticatedUser user = permissionGuard.currentUser();
        return ApiResponse.ok("Session loaded", userService.getCurrentSessionSummary(user));
    }

    @GetMapping("/profile")
    public ApiResponse<UserProfile> getProfile() {
        return ApiResponse.ok(userService.getProfile(permissionGuard.currentUser().getUid()));
    }

    @PutMapping("/profile")
    public ApiResponse<UserProfile> updateProfile(@Valid @RequestBody ProfileUpdateRequest req) {
        UserProfile updated = userService.updateProfile(permissionGuard.currentUser().getUid(), req);
        return ApiResponse.ok("Profile updated", updated);
    }

    @PostMapping("/fcm-token")
    public ApiResponse<Void> registerFcmToken(@RequestBody Map<String, String> body) {
        userService.registerFcmToken(permissionGuard.currentUser().getUid(), body.get("token"));
        return ApiResponse.ok("FCM token registered", null);
    }

    @PostMapping("/deactivate")
    public ApiResponse<UserProfile> deactivateSelf() {
        return ApiResponse.ok("Account deactivated", userService.deactivateSelf(permissionGuard.currentUser().getUid()));
    }

    @PostMapping("/partner-onboarding")
    public ApiResponse<UserProfile> partnerOnboarding(@Valid @RequestBody RoleUpgradeRequest req) {
        return ApiResponse.ok("Role updated", userService.requestPartnerOnboarding(permissionGuard.currentUser().getUid(), req));
    }

    @GetMapping("/addresses")
    public ApiResponse<List<UserAddress>> listAddresses() {
        return ApiResponse.ok(userService.listAddresses(permissionGuard.currentUser().getUid()));
    }

    @PostMapping("/addresses")
    public ApiResponse<UserAddress> addAddress(@Valid @RequestBody AddressRequest req) {
        return ApiResponse.ok("Address saved", userService.addAddress(permissionGuard.currentUser().getUid(), req));
    }

    @PutMapping("/addresses/{addressId}")
    public ApiResponse<UserAddress> updateAddress(@PathVariable String addressId, @Valid @RequestBody AddressRequest req) {
        return ApiResponse.ok("Address updated", userService.updateAddress(permissionGuard.currentUser().getUid(), addressId, req));
    }

    @DeleteMapping("/addresses/{addressId}")
    public ApiResponse<Void> deleteAddress(@PathVariable String addressId) {
        userService.deleteAddress(permissionGuard.currentUser().getUid(), addressId);
        return ApiResponse.ok("Address deleted", null);
    }
}
