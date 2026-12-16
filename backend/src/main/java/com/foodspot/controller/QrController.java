package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.DineInSessionRequest;
import com.foodspot.dto.GuestTableOrderRequest;
import com.foodspot.dto.PaymentCreateRequest;
import com.foodspot.dto.PaymentVerifyRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.invoice.PdfInvoiceGenerator;
import com.foodspot.model.DineInSession;
import com.foodspot.model.Order;
import com.foodspot.model.OrderStatus;
import com.foodspot.model.PaymentRecord;
import com.foodspot.model.PaymentStatus;
import com.foodspot.model.QrCodeRecord;
import com.foodspot.repository.OrderRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.OrderService;
import com.foodspot.service.PaymentService;
import com.foodspot.service.QrService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final OrderService orderService;
    private final PaymentService paymentService;
    private PdfInvoiceGenerator pdfInvoiceGenerator;

    public QrController(
            QrService qrService,
            OrderRepository orderRepository,
            PermissionGuard permissionGuard,
            OrderService orderService,
            PaymentService paymentService) {
        this.qrService = qrService;
        this.orderRepository = orderRepository;
        this.permissionGuard = permissionGuard;
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    @Autowired(required = false)
    public void setPdfInvoiceGenerator(PdfInvoiceGenerator pdfInvoiceGenerator) {
        this.pdfInvoiceGenerator = pdfInvoiceGenerator;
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

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr/website")
    public ApiResponse<Map<String, Object>> getWebsiteQr(@PathVariable String restaurantId) {
        return ApiResponse.ok(qrService.getWebsiteQrDetails(permissionGuard.currentUser(), restaurantId));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr/website/png")
    public ResponseEntity<byte[]> downloadWebsiteQrPng(@PathVariable String restaurantId) {
        byte[] png = qrService.renderWebsiteQrPng(permissionGuard.currentUser(), restaurantId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-website-google-qr.png\"")
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/qr/website/pdf")
    public ResponseEntity<byte[]> downloadWebsiteQrPdf(@PathVariable String restaurantId) {
        byte[] pdf = qrService.renderWebsiteQrPdf(permissionGuard.currentUser(), restaurantId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-website-google-poster.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PatchMapping("/api/owner/restaurants/{restaurantId}/qr/status")
    public ApiResponse<QrCodeRecord> setRestaurantQrStatus(
            @PathVariable String restaurantId,
            @RequestBody Map<String, Boolean> body) {
        return ApiResponse.ok("QR status updated",
                qrService.setRestaurantQrStatus(permissionGuard.currentUser(), restaurantId, Boolean.TRUE.equals(body.get("active"))));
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

    @GetMapping("/api/public/restaurants/{restaurantId}/tables")
    public ApiResponse<List<Map<String, Object>>> listPublicTables(@PathVariable String restaurantId) {
        return ApiResponse.ok(qrService.listPublicTables(restaurantId));
    }

    @GetMapping("/api/public/restaurants/{restaurantId}/common-qr")
    public ApiResponse<Map<String, String>> getCommonQrToken(@PathVariable String restaurantId) {
        String token = qrService.getPublicCommonQrToken(restaurantId);
        return ApiResponse.ok(token != null ? Map.of("token", token) : Map.of());
    }

    @PostMapping("/api/public/dine-in/sessions")
    public ApiResponse<DineInSession> openDineInSession(@Valid @RequestBody DineInSessionRequest req) {
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        return ApiResponse.ok("Dine-in session active", qrService.openOrResumeDineInSession(req, optionalUser));
    }

    @GetMapping("/api/public/dine-in/sessions/{sessionId}/orders")
    public ApiResponse<List<Order>> listSessionOrders(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-Session-Token", required = false) String sessionToken) {
        DineInSession session = qrService.validateActiveSession(sessionId);
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        qrService.verifySessionCaller(session, sessionToken, optionalUser);
        return ApiResponse.ok(orderRepository.findByDineInSessionId(sessionId).stream()
                .filter(o -> o.getStatus() != OrderStatus.AWAITING_PAYMENT)
                .toList());
    }

    @PostMapping("/api/public/dine-in/sessions/{sessionId}/orders")
    public ApiResponse<Order> placeGuestTableOrder(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-Session-Token", required = false) String sessionToken,
            @Valid @RequestBody GuestTableOrderRequest req) {
        DineInSession session = qrService.validateActiveSession(sessionId);
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        qrService.verifySessionCaller(session, sessionToken, optionalUser);
        return ApiResponse.ok("Table order created; complete payment to send to kitchen",
                orderService.placeGuestTableOrder(session, req, optionalUser));
    }

    @PostMapping("/api/public/dine-in/sessions/{sessionId}/payments/create")
    public ApiResponse<Map<String, Object>> createGuestSessionPayment(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-Session-Token", required = false) String sessionToken,
            @Valid @RequestBody PaymentCreateRequest req) {
        DineInSession session = qrService.validateActiveSession(sessionId);
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        qrService.verifySessionCaller(session, sessionToken, optionalUser);
        return ApiResponse.ok("Payment initiated", paymentService.createGuestSessionPaymentIntent(session, req));
    }

    @PostMapping("/api/public/dine-in/sessions/{sessionId}/payments/verify")
    public ApiResponse<PaymentRecord> verifyGuestSessionPayment(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-Session-Token", required = false) String sessionToken,
            @Valid @RequestBody PaymentVerifyRequest req) {
        DineInSession session = qrService.validateActiveSession(sessionId);
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        qrService.verifySessionCaller(session, sessionToken, optionalUser);
        return ApiResponse.ok("Payment verified", paymentService.verifyGuestSessionPayment(session, req));
    }

    @GetMapping("/api/public/dine-in/sessions/{sessionId}/orders/{orderId}/invoice")
    public ResponseEntity<byte[]> downloadGuestSessionInvoice(
            @PathVariable String sessionId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-Session-Token", required = false) String sessionToken) {
        DineInSession session = qrService.validateActiveSession(sessionId);
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        qrService.verifySessionCaller(session, sessionToken, optionalUser);

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!sessionId.equals(order.getDineInSessionId())) {
            throw new ForbiddenException("Order does not belong to this table session");
        }
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT
                || (order.getPaymentStatus() != PaymentStatus.SUCCESS
                    && order.getPaymentStatus() != PaymentStatus.PARTIALLY_REFUNDED
                    && order.getPaymentStatus() != PaymentStatus.REFUNDED)) {
            throw new BadRequestException("PAYMENT_REQUIRED",
                    "Downloadable PDF bill is available immediately after payment confirmation.");
        }
        PdfInvoiceGenerator generator = pdfInvoiceGenerator != null ? pdfInvoiceGenerator : new PdfInvoiceGenerator();
        byte[] pdf = generator.generateInvoicePdf(order);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-bill-" + order.getOrderNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/api/public/dine-in/sessions/{sessionId}/request-bill")
    public ApiResponse<DineInSession> requestBill(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-Session-Token", required = false) String sessionToken) {
        AuthenticatedUser optionalUser = permissionGuard.optionalCurrentUser().orElse(null);
        return ApiResponse.ok("Bill requested", qrService.requestBill(sessionId, sessionToken, optionalUser));
    }

    @GetMapping("/api/owner/restaurants/{restaurantId}/dine-in/sessions")
    public ApiResponse<List<DineInSession>> listActiveSessions(@PathVariable String restaurantId) {
        return ApiResponse.ok(qrService.listActiveSessions(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/owner/restaurants/{restaurantId}/dine-in/sessions/{sessionId}/close")
    public ApiResponse<DineInSession> closeDineInSession(
            @PathVariable String restaurantId,
            @PathVariable String sessionId) {
        return ApiResponse.ok("Dine-in session closed",
                qrService.closeSession(permissionGuard.currentUser(), restaurantId, sessionId));
    }
}
