package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.CartItemAddRequest;
import com.foodspot.dto.CartItemUpdateRequest;
import com.foodspot.model.OrderType;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.CartService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;
    private final PermissionGuard permissionGuard;

    public CartController(CartService cartService, PermissionGuard permissionGuard) {
        this.cartService = cartService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> getCart(@RequestParam(defaultValue = "DELIVERY") OrderType orderType) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok(cartService.getCartSummary(user.getUid(), orderType));
    }

    @PostMapping("/items")
    public ApiResponse<Map<String, Object>> addItem(@Valid @RequestBody CartItemAddRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Added to cart", cartService.addItem(user.getUid(), req));
    }

    @PutMapping("/items/{itemId}")
    public ApiResponse<Map<String, Object>> updateItem(
            @PathVariable String itemId,
            @Valid @RequestBody CartItemUpdateRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Cart updated", cartService.updateItem(user.getUid(), itemId, req));
    }

    @DeleteMapping("/items/{itemId}")
    public ApiResponse<Map<String, Object>> removeItem(@PathVariable String itemId) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Item removed", cartService.removeItem(user.getUid(), itemId));
    }

    @DeleteMapping
    public ApiResponse<Void> clearCart() {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        cartService.clearCart(user.getUid());
        return ApiResponse.ok("Cart cleared", null);
    }
}
