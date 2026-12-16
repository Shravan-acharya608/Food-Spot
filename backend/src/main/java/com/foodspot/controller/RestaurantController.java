package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.PayoutSetupRequest;
import com.foodspot.dto.RestaurantRequest;
import com.foodspot.dto.StaffAssignRequest;
import com.foodspot.dto.UpiLookupRequest;
import com.foodspot.model.OrderSource;
import com.foodspot.model.Restaurant;
import com.foodspot.model.StaffMember;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.PayoutSetupService;
import com.foodspot.service.QrService;
import com.foodspot.service.RestaurantService;
import com.foodspot.service.StaffService;
import com.foodspot.service.WhatsAppChatbotService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class RestaurantController {

    private final RestaurantService restaurantService;
    private final StaffService staffService;
    private final QrService qrService;
    private final WhatsAppChatbotService whatsAppChatbotService;
    private final PermissionGuard permissionGuard;
    private PayoutSetupService payoutSetupService;

    public RestaurantController(
            RestaurantService restaurantService,
            StaffService staffService,
            QrService qrService,
            WhatsAppChatbotService whatsAppChatbotService,
            PermissionGuard permissionGuard) {
        this.restaurantService = restaurantService;
        this.staffService = staffService;
        this.qrService = qrService;
        this.whatsAppChatbotService = whatsAppChatbotService;
        this.permissionGuard = permissionGuard;
    }

    @Autowired(required = false)
    public void setPayoutSetupService(PayoutSetupService payoutSetupService) {
        this.payoutSetupService = payoutSetupService;
    }

    @GetMapping("/api/restaurants")
    public ApiResponse<Map<String, Object>> discoverRestaurants(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String cuisine,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String vendorType,
            @RequestParam(required = false) Boolean vegOnly,
            @RequestParam(required = false) String priceTier,
            @RequestParam(required = false) Double minRating,
            @RequestParam(required = false) Boolean deliveryAvailable,
            @RequestParam(required = false) Boolean openNow,
            @RequestParam(defaultValue = "popularity") String sortBy,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return ApiResponse.ok(restaurantService.discoverPublicRestaurants(
                query, cuisine, location, vendorType, vegOnly, priceTier, minRating, deliveryAvailable, openNow, sortBy, page, size));
    }

    @GetMapping("/api/restaurants/{restaurantId}")
    public ApiResponse<Map<String, Object>> getPublicRestaurant(@PathVariable String restaurantId) {
        Restaurant r = restaurantService.getPublicById(restaurantId);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("restaurant", r);
        out.put("acceptingOrders", restaurantService.isAcceptingOrdersNow(r));
        out.put("whatsappLink", whatsAppChatbotService.buildRestaurantWhatsAppLink(r));
        String qrTok = qrService.getPublicCommonQrToken(r.getId());
        if (qrTok != null) out.put("commonQrToken", qrTok);
        return ApiResponse.ok(out);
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
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("restaurant", r);
        out.put("acceptingOrders", restaurantService.isAcceptingOrdersNow(r));
        out.put("whatsappLink", whatsAppChatbotService.buildRestaurantWhatsAppLink(r));
        String qrTok = qrService.getPublicCommonQrToken(r.getId());
        if (qrTok != null) out.put("commonQrToken", qrTok);
        return ApiResponse.ok(out);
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

    @GetMapping("/api/owner/restaurants/{restaurantId}/payout")
    public ApiResponse<Map<String, Object>> getPayoutSetup(@PathVariable String restaurantId) {
        return ApiResponse.ok(payoutSetupService.getOwnerPayoutView(permissionGuard.currentUser(), restaurantId));
    }

    @PutMapping("/api/owner/restaurants/{restaurantId}/payout")
    public ApiResponse<Map<String, Object>> savePayoutSetup(
            @PathVariable String restaurantId,
            @Valid @RequestBody PayoutSetupRequest req) {
        return ApiResponse.ok("Bank & direct payout details saved",
                payoutSetupService.saveOwnerPayoutSetup(permissionGuard.currentUser(), restaurantId, req));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/payout/register-route")
    public ApiResponse<Map<String, Object>> registerRouteAccount(@PathVariable String restaurantId) {
        return ApiResponse.ok("Razorpay Route direct bank account linked",
                payoutSetupService.registerRazorpayRouteAccount(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/payout/lookup-upi")
    public ApiResponse<Map<String, Object>> lookupOwnerUpi(
            @PathVariable String restaurantId,
            @Valid @RequestBody UpiLookupRequest req) {
        return ApiResponse.ok("UPI lookup completed",
                payoutSetupService.lookupUpiByMobile(permissionGuard.currentUser(), restaurantId, req));
    }

    @PostMapping("/api/owner/payout/lookup-upi")
    public ApiResponse<Map<String, Object>> lookupOwnerUpiOnboarding(@Valid @RequestBody UpiLookupRequest req) {
        return ApiResponse.ok("UPI lookup completed",
                payoutSetupService.lookupUpiByMobile(permissionGuard.currentUser(), null, req));
    }
}
