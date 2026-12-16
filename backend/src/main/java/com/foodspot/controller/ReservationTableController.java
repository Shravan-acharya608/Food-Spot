package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.ReservationCreateRequest;
import com.foodspot.dto.ReservationStatusRequest;
import com.foodspot.dto.TableRequest;
import com.foodspot.model.Reservation;
import com.foodspot.model.RestaurantTable;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.TableReservationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class ReservationTableController {

    private final TableReservationService service;
    private final PermissionGuard permissionGuard;

    public ReservationTableController(TableReservationService service, PermissionGuard permissionGuard) {
        this.service = service;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/api/public/restaurants/{restaurantId}/availability")
    public ApiResponse<Map<String, Object>> checkAvailability(
            @PathVariable String restaurantId,
            @RequestParam String date,
            @RequestParam String time,
            @RequestParam(defaultValue = "2") int guestCount) {
        return ApiResponse.ok(service.checkAvailability(restaurantId, date, time, guestCount));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/tables")
    public ApiResponse<List<RestaurantTable>> listTables(@PathVariable String restaurantId) {
        return ApiResponse.ok(service.listTables(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/tables")
    public ApiResponse<RestaurantTable> createTable(
            @PathVariable String restaurantId,
            @Valid @RequestBody TableRequest req) {
        return ApiResponse.ok("Table created", service.createTable(permissionGuard.currentUser(), restaurantId, req));
    }

    @PutMapping("/api/owner/restaurants/{restaurantId}/tables/{tableId}")
    public ApiResponse<RestaurantTable> updateTable(
            @PathVariable String restaurantId,
            @PathVariable String tableId,
            @Valid @RequestBody TableRequest req) {
        return ApiResponse.ok("Table updated", service.updateTable(permissionGuard.currentUser(), restaurantId, tableId, req));
    }

    @DeleteMapping("/api/owner/restaurants/{restaurantId}/tables/{tableId}")
    public ApiResponse<Void> deleteTable(@PathVariable String restaurantId, @PathVariable String tableId) {
        service.deleteTable(permissionGuard.currentUser(), restaurantId, tableId);
        return ApiResponse.ok("Table deleted", null);
    }

    @PostMapping("/api/reservations")
    public ApiResponse<Reservation> createReservation(@Valid @RequestBody ReservationCreateRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Reservation submitted", service.createReservation(user, req));
    }

    @GetMapping("/api/me/reservations")
    public ApiResponse<List<Reservation>> myReservations() {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok(service.listCustomerReservations(user.getUid()));
    }

    @GetMapping("/api/restaurant/reservations")
    public ApiResponse<List<Reservation>> restaurantReservations(@RequestParam String restaurantId) {
        return ApiResponse.ok(service.listRestaurantReservations(permissionGuard.currentUser(), restaurantId));
    }

    @PatchMapping("/api/reservations/{reservationId}/status")
    public ApiResponse<Reservation> updateReservationStatus(
            @PathVariable String reservationId,
            @Valid @RequestBody ReservationStatusRequest req) {
        return ApiResponse.ok("Reservation updated",
                service.updateReservationStatus(permissionGuard.currentUser(), reservationId, req));
    }

    @PostMapping("/api/reservations/{reservationId}/check-in")
    public ApiResponse<Map<String, Object>> checkInAndLink(
            @PathVariable String reservationId,
            @RequestBody(required = false) Map<String, String> body) {
        String tableId = body != null ? body.get("tableId") : null;
        String orderId = body != null ? body.get("orderId") : null;
        return ApiResponse.ok("Guest checked in",
                service.checkInAndLinkOrder(permissionGuard.currentUser(), reservationId, tableId, orderId));
    }
}
