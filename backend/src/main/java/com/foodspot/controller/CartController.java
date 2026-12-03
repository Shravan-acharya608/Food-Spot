package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.CartItemAddRequest;
import com.foodspot.dto.CartItemUpdateRequest;
import com.foodspot.model.OrderType;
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
        return ApiResponse.ok(cartService.getCartSummary(permissionGuard.currentUser().getUid(), orderType));
    }

    @PostMapping("/items")
    public ApiResponse<Map<String, Object>> addItem(@Valid @RequestBody CartItemAddRequest req) {
        return ApiResponse.ok("Added to cart", cartService.addItem(permissionGuard.currentUser().getUid(), req));
    }

    @PutMapping("/items/{itemId}")
    public ApiResponse<Map<String, Object>> updateItem(
            @PathVariable String itemId,
            @Valid @RequestBody CartItemUpdateRequest req) {
        return ApiResponse.ok("Cart updated", cartService.updateItem(permissionGuard.currentUser().getUid(), itemId, req));
    }

    @DeleteMapping("/items/{itemId}")
    public ApiResponse<Map<String, Object>> removeItem(@PathVariable String itemId) {
        return ApiResponse.ok("Item removed", cartService.removeItem(permissionGuard.currentUser().getUid(), itemId));
    }

    @DeleteMapping
    public ApiResponse<Void> clearCart() {
        cartService.clearCart(permissionGuard.currentUser().getUid());
        return ApiResponse.ok("Cart cleared", null);
    }
}
