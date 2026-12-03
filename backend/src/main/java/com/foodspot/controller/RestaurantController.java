package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.RestaurantRequest;
import com.foodspot.dto.StaffAssignRequest;
import com.foodspot.model.OrderSource;
import com.foodspot.model.Restaurant;
import com.foodspot.model.StaffMember;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.QrService;
import com.foodspot.service.RestaurantService;
import com.foodspot.service.StaffService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class RestaurantController {

    private final RestaurantService restaurantService;
    private final StaffService staffService;
    private final QrService qrService;
    private final PermissionGuard permissionGuard;

    public RestaurantController(
            RestaurantService restaurantService,
            StaffService staffService,
            QrService qrService,
            PermissionGuard permissionGuard) {
        this.restaurantService = restaurantService;
        this.staffService = staffService;
        this.qrService = qrService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/api/restaurants")
    public ApiResponse<Map<String, Object>> discoverRestaurants(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String cuisine,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) Boolean vegOnly,
            @RequestParam(required = false) String priceTier,
            @RequestParam(required = false) Double minRating,
            @RequestParam(required = false) Boolean deliveryAvailable,
            @RequestParam(required = false) Boolean openNow,
            @RequestParam(defaultValue = "popularity") String sortBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return ApiResponse.ok(restaurantService.discoverPublicRestaurants(
                query, cuisine, location, vegOnly, priceTier, minRating, deliveryAvailable, openNow, sortBy, page, size));
    }

    @GetMapping("/api/restaurants/{restaurantId}")
    public ApiResponse<Map<String, Object>> getPublicRestaurant(@PathVariable String restaurantId) {
        Restaurant r = restaurantService.getPublicById(restaurantId);
        return ApiResponse.ok(Map.of(
                "restaurant", r,
                "acceptingOrders", restaurantService.isAcceptingOrdersNow(r)
        ));
    }

    @GetMapping("/api/restaurants/slug/{slug}")
    public ApiResponse<Map<String, Object>> getPublicBySlug(
            @PathVariable String slug,
            @RequestParam(required = false, defaultValue = "DIRECT") String source) {
        Restaurant r = restaurantService.getPublicBySlug(slug);
        OrderSource parsed = OrderSource.DIRECT;
        try {
            parsed = OrderSource.valueOf(source.trim().toUpperCase());
        } catch (Exception ignored) {}
        qrService.recordEvent(r.getId(), null, null, "PAGE_VISIT", parsed, null);
        return ApiResponse.ok(Map.of(
                "restaurant", r,
                "acceptingOrders", restaurantService.isAcceptingOrdersNow(r)
        ));
    }

    @PostMapping("/api/restaurants")
    public ApiResponse<Restaurant> registerRestaurant(@Valid @RequestBody RestaurantRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        return ApiResponse.ok("Restaurant submitted for admin approval", restaurantService.registerRestaurant(user, req));
    }

    @PutMapping("/api/restaurants/{restaurantId}")
    public ApiResponse<Restaurant> updateRestaurant(
            @PathVariable String restaurantId,
            @Valid @RequestBody RestaurantRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        return ApiResponse.ok("Restaurant updated", restaurantService.updateRestaurant(user, restaurantId, req));
    }

    @GetMapping("/api/owner/restaurants")
    public ApiResponse<List<Restaurant>> listOwnerRestaurants() {
        return ApiResponse.ok(restaurantService.listOwnerAndAssignedRestaurants(permissionGuard.currentUser()));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/google-business-setup")
    public ApiResponse<Restaurant> markGoogleBusinessSetup(
            @PathVariable String restaurantId,
            @RequestBody Map<String, Boolean> body) {
        boolean completed = Boolean.TRUE.equals(body.get("completed"));
        return ApiResponse.ok("Google Business setup status updated",
                restaurantService.markGoogleBusinessSetup(permissionGuard.currentUser(), restaurantId, completed));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/staff")
    public ApiResponse<List<StaffMember>> listStaff(@PathVariable String restaurantId) {
        return ApiResponse.ok(staffService.listStaff(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/staff")
    public ApiResponse<StaffMember> assignStaff(
            @PathVariable String restaurantId,
            @Valid @RequestBody StaffAssignRequest req) {
        return ApiResponse.ok("Staff member assigned", staffService.assignStaff(permissionGuard.currentUser(), restaurantId, req));
    }

    @DeleteMapping("/api/owner/restaurants/{restaurantId}/staff/{staffUid}")
    public ApiResponse<Void> removeStaff(@PathVariable String restaurantId, @PathVariable String staffUid) {
        staffService.removeStaff(permissionGuard.currentUser(), restaurantId, staffUid);
        return ApiResponse.ok("Staff member removed", null);
    }
}
