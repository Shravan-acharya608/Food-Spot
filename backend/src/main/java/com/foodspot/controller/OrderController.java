package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.OrderArrivalRequest;
import com.foodspot.dto.OrderCancelRequest;
import com.foodspot.dto.OrderCreateRequest;
import com.foodspot.dto.OrderScheduleAdjustRequest;
import com.foodspot.dto.OrderStatusUpdateRequest;
import com.foodspot.model.Order;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class OrderController {

    private final OrderService orderService;
    private final PermissionGuard permissionGuard;

    public OrderController(OrderService orderService, PermissionGuard permissionGuard) {
        this.orderService = orderService;
        this.permissionGuard = permissionGuard;
    }

    @PostMapping("/api/orders")
    public ApiResponse<Order> placeOrder(@Valid @RequestBody OrderCreateRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Order placed successfully", orderService.placeOrder(user, req));
    }

    @GetMapping("/api/orders/{orderId}")
    public ApiResponse<Map<String, Object>> getOrder(@PathVariable String orderId) {
        return ApiResponse.ok(orderService.getOrderDetails(permissionGuard.currentUser(), orderId));
    }

    @GetMapping("/api/me/orders")
    public ApiResponse<List<Order>> myOrders() {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok(orderService.listCustomerOrders(user.getUid()));
    }

    @GetMapping("/api/me/orders/claimable")
    public ApiResponse<List<Order>> claimableAdvanceOrders(@RequestParam(required = false) String restaurantId) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok(orderService.listClaimableAdvanceOrders(user.getUid(), restaurantId));
    }

    @GetMapping("/api/restaurant/orders")
    public ApiResponse<List<Order>> restaurantOrders(@RequestParam String restaurantId) {
        return ApiResponse.ok(orderService.listRestaurantOrders(permissionGuard.currentUser(), restaurantId));
    }

    @PatchMapping("/api/orders/{orderId}/status")
    public ApiResponse<Order> updateStatus(
            @PathVariable String orderId,
            @Valid @RequestBody OrderStatusUpdateRequest req) {
        return ApiResponse.ok("Order status updated", orderService.updateOrderStatus(permissionGuard.currentUser(), orderId, req));
    }

    @PatchMapping("/api/orders/{orderId}/schedule")
    public ApiResponse<Order> adjustSchedule(
            @PathVariable String orderId,
            @Valid @RequestBody OrderScheduleAdjustRequest req) {
        return ApiResponse.ok("Order preparation schedule updated", orderService.adjustOrderSchedule(permissionGuard.currentUser(), orderId, req));
    }

    @PostMapping("/api/orders/{orderId}/arrive")
    public ApiResponse<Map<String, Object>> confirmArrival(
            @PathVariable String orderId,
            @RequestBody OrderArrivalRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Arrival confirmed and table linked",
                orderService.confirmArrivalAndAssignTable(user, orderId, req));
    }

    @PostMapping("/api/orders/{orderId}/cancel")
    public ApiResponse<Order> cancelOrder(
            @PathVariable String orderId,
            @Valid @RequestBody OrderCancelRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Order cancelled", orderService.cancelByCustomer(user, orderId, req));
    }

    @PostMapping("/api/orders/{orderId}/reorder")
    public ApiResponse<Map<String, Object>> reorder(@PathVariable String orderId) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Items added to cart", orderService.reorderToCart(user, orderId));
    }
}
