package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.CouponRequest;
import com.foodspot.dto.CouponValidateRequest;
import com.foodspot.model.Coupon;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.CouponService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class CouponController {

    private final CouponService couponService;
    private final PermissionGuard permissionGuard;

    public CouponController(CouponService couponService, PermissionGuard permissionGuard) {
        this.couponService = couponService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/api/restaurants/{restaurantId}/coupons/public")
    public ApiResponse<List<Coupon>> listPublic(@PathVariable String restaurantId) {
        return ApiResponse.ok(couponService.listPublicOffers(restaurantId));
    }

    @PostMapping("/api/coupons/validate")
    public ApiResponse<Map<String, Object>> validateCoupon(@Valid @RequestBody CouponValidateRequest req) {
        CouponService.CouponValidationResult res = couponService.validateAndComputeDiscount(
                req.getRestaurantId(), req.getCode(), permissionGuard.currentUser().getUid(), req.getSubtotal());
        return ApiResponse.ok("Coupon applied", Map.of(
                "code", res.coupon().getCode(),
                "discountAmount", res.discountAmount(),
                "coupon", res.coupon()
        ));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/coupons")
    public ApiResponse<List<Coupon>> listManage(@PathVariable String restaurantId) {
        return ApiResponse.ok(couponService.listForRestaurantManage(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/coupons")
    public ApiResponse<Coupon> createCoupon(@PathVariable String restaurantId, @Valid @RequestBody CouponRequest req) {
        return ApiResponse.ok("Coupon created", couponService.createCoupon(permissionGuard.currentUser(), restaurantId, req));
    }

    @PutMapping("/api/owner/restaurants/{restaurantId}/coupons/{couponId}")
    public ApiResponse<Coupon> updateCoupon(
            @PathVariable String restaurantId,
            @PathVariable String couponId,
            @Valid @RequestBody CouponRequest req) {
        return ApiResponse.ok("Coupon updated", couponService.updateCoupon(permissionGuard.currentUser(), restaurantId, couponId, req));
    }

    @DeleteMapping("/api/owner/restaurants/{restaurantId}/coupons/{couponId}")
    public ApiResponse<Void> deleteCoupon(@PathVariable String restaurantId, @PathVariable String couponId) {
        couponService.deleteCoupon(permissionGuard.currentUser(), restaurantId, couponId);
        return ApiResponse.ok("Coupon deleted", null);
    }
}
