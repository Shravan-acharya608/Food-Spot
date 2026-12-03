package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.DineInSessionRequest;
import com.foodspot.model.DineInSession;
import com.foodspot.model.Order;
import com.foodspot.model.QrCodeRecord;
import com.foodspot.repository.OrderRepository;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.QrService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class QrController {

    private final QrService qrService;
    private final OrderRepository orderRepository;
    private final PermissionGuard permissionGuard;

    public QrController(QrService qrService, OrderRepository orderRepository, PermissionGuard permissionGuard) {
        this.qrService = qrService;
        this.orderRepository = orderRepository;
        this.permissionGuard = permissionGuard;
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/qr")
    public ApiResponse<QrCodeRecord> generateRestaurantQr(
            @PathVariable String restaurantId,
            @RequestParam(defaultValue = "false") boolean regenerate) {
        return ApiResponse.ok("Restaurant QR ready",
                qrService.generateOrRegenerateRestaurantQr(permissionGuard.currentUser(), restaurantId, regenerate));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr")
    public ApiResponse<QrCodeRecord> getRestaurantQr(@PathVariable String restaurantId) {
        return ApiResponse.ok(qrService.getRestaurantQr(permissionGuard.currentUser(), restaurantId));
    }

    @PatchMapping("/api/owner/restaurants/{restaurantId}/qr/status")
    public ApiResponse<QrCodeRecord> setRestaurantQrStatus(
            @PathVariable String restaurantId,
            @RequestBody Map<String, Boolean> body) {
        return ApiResponse.ok("QR status updated",
                qrService.setRestaurantQrStatus(permissionGuard.currentUser(), restaurantId, Boolean.TRUE.equals(body.get("active"))));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/tables/{tableId}/qr")
    public ApiResponse<QrCodeRecord> generateTableQr(
            @PathVariable String restaurantId,
            @PathVariable String tableId,
            @RequestParam(defaultValue = "false") boolean regenerate) {
        return ApiResponse.ok("Table QR ready",
                qrService.generateTableQr(permissionGuard.currentUser(), restaurantId, tableId, regenerate));
    }

    @DeleteMapping("/api/owner/restaurants/{restaurantId}/tables/{tableId}/qr")
    public ApiResponse<QrCodeRecord> deactivateTableQr(
            @PathVariable String restaurantId,
            @PathVariable String tableId) {
        return ApiResponse.ok("Table QR deactivated",
                qrService.deactivateTableQr(permissionGuard.currentUser(), restaurantId, tableId));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr/{token}/png")
    public ResponseEntity<byte[]> downloadQrPng(@PathVariable String restaurantId, @PathVariable String token) {
        byte[] png = qrService.renderQrPng(permissionGuard.currentUser(), restaurantId, token);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-qr-" + token.substring(0, Math.min(8, token.length())) + ".png\"")
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr/{token}/pdf")
    public ResponseEntity<byte[]> downloadQrPdf(@PathVariable String restaurantId, @PathVariable String token) {
        byte[] pdf = qrService.renderQrPdf(permissionGuard.currentUser(), restaurantId, token);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-qr-poster.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr/stats")
    public ApiResponse<Map<String, Object>> getQrStats(@PathVariable String restaurantId) {
        return ApiResponse.ok(qrService.getQrStats(permissionGuard.currentUser(), restaurantId));
    }

    @GetMapping("/api/public/qr/{token}")
    public ApiResponse<Map<String, Object>> validatePublicQr(@PathVariable String token) {
        return ApiResponse.ok(qrService.validatePublicQrToken(token));
    }

    @PostMapping("/api/public/dine-in/sessions")
    public ApiResponse<DineInSession> openDineInSession(@Valid @RequestBody DineInSessionRequest req) {
        return ApiResponse.ok("Dine-in session active", qrService.openOrResumeDineInSession(req.getQrToken()));
    }

    @GetMapping("/api/public/dine-in/sessions/{sessionId}/orders")
    public ApiResponse<List<Order>> listSessionOrders(@PathVariable String sessionId) {
        qrService.validateActiveSession(sessionId);
        return ApiResponse.ok(orderRepository.findByDineInSessionId(sessionId));
    }

    @PostMapping("/api/public/dine-in/sessions/{sessionId}/request-bill")
    public ApiResponse<DineInSession> requestBill(@PathVariable String sessionId) {
        return ApiResponse.ok("Bill requested", qrService.requestBill(sessionId));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/dine-in/sessions/{sessionId}/close")
    public ApiResponse<DineInSession> closeDineInSession(
            @PathVariable String restaurantId,
            @PathVariable String sessionId) {
        return ApiResponse.ok("Dine-in session closed",
                qrService.closeSession(permissionGuard.currentUser(), restaurantId, sessionId));
    }
}
