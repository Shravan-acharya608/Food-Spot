package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.KitchenSettingsRequest;
import com.foodspot.model.KitchenAnnouncement;
import com.foodspot.model.Restaurant;
import com.foodspot.model.StaffPermission;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.KitchenAssistantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class KitchenController {

    private final KitchenAssistantService kitchenAssistantService;
    private final RestaurantRepository restaurantRepository;
    private final PermissionGuard permissionGuard;

    public KitchenController(
            KitchenAssistantService kitchenAssistantService,
            RestaurantRepository restaurantRepository,
            PermissionGuard permissionGuard) {
        this.kitchenAssistantService = kitchenAssistantService;
        this.restaurantRepository = restaurantRepository;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/api/restaurant/kitchen/board")
    public ApiResponse<Map<String, Object>> getKitchenBoard(@RequestParam String restaurantId) {
        return ApiResponse.ok(kitchenAssistantService.getKitchenBoard(permissionGuard.currentUser(), restaurantId));
    }

    @PatchMapping("/api/restaurant/kitchen/settings")
    public ApiResponse<Restaurant> updateKitchenSettings(
            @RequestParam String restaurantId,
            @Valid @RequestBody KitchenSettingsRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        Restaurant r = permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_RESTAURANT_PROFILE);
        if (req.getKitchenConcurrentCapacity() != null) {
            r.setKitchenConcurrentCapacity(req.getKitchenConcurrentCapacity());
        }
        if (req.getKitchenBusyExtraMinutes() != null) {
            r.setKitchenBusyExtraMinutes(req.getKitchenBusyExtraMinutes());
        }
        r.setUpdatedAt(System.currentTimeMillis());
        return ApiResponse.ok("Kitchen capacity & busy mode updated", restaurantRepository.save(r));
    }

    @PostMapping("/api/restaurant/kitchen/announcements/{announcementId}/acknowledge")
    public ApiResponse<KitchenAnnouncement> acknowledgeAnnouncement(@PathVariable String announcementId) {
        return ApiResponse.ok("Announcement acknowledged",
                kitchenAssistantService.acknowledgeAnnouncement(permissionGuard.currentUser(), announcementId));
    }

    @PostMapping("/api/restaurant/kitchen/announcements/acknowledge-all")
    public ApiResponse<Map<String, Integer>> acknowledgeAll(@RequestParam String restaurantId) {
        int count = kitchenAssistantService.acknowledgeAllForRestaurant(permissionGuard.currentUser(), restaurantId);
        return ApiResponse.ok("All announcements acknowledged", Map.of("updatedCount", count));
    }
}
