package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.invoice.PdfInvoiceGenerator;
import com.foodspot.model.Order;
import com.foodspot.model.StaffPermission;
import com.foodspot.repository.OrderRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.AnalyticsService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
public class AnalyticsInvoiceController {

    private final AnalyticsService analyticsService;
    private final OrderRepository orderRepository;
    private final PdfInvoiceGenerator pdfInvoiceGenerator;
    private final PermissionGuard permissionGuard;

    public AnalyticsInvoiceController(
            AnalyticsService analyticsService,
            OrderRepository orderRepository,
            PdfInvoiceGenerator pdfInvoiceGenerator,
            PermissionGuard permissionGuard) {
        this.analyticsService = analyticsService;
        this.orderRepository = orderRepository;
        this.pdfInvoiceGenerator = pdfInvoiceGenerator;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/api/restaurant/analytics")
    public ApiResponse<Map<String, Object>> analytics(
            @RequestParam String restaurantId,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate) {
        return ApiResponse.ok(analyticsService.getRestaurantAnalytics(permissionGuard.currentUser(), restaurantId, fromDate, toDate));
    }

    @GetMapping("/api/restaurant/analytics/export/csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam String restaurantId,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate) {
        String csv = analyticsService.exportCsv(permissionGuard.currentUser(), restaurantId, fromDate, toDate);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-report-" + restaurantId + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/api/restaurant/analytics/export/pdf")
    public ResponseEntity<byte[]> exportPdf(
            @RequestParam String restaurantId,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate) {
        byte[] pdf = analyticsService.exportPdf(permissionGuard.currentUser(), restaurantId, fromDate, toDate);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"foodspot-report-" + restaurantId + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/api/orders/{orderId}/invoice")
    public ResponseEntity<byte[]> downloadInvoice(@PathVariable String orderId) {
        AuthenticatedUser user = permissionGuard.currentUser();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        boolean isCustomer = user.getUid().equals(order.getCustomerUid());
        boolean isRestaurant = permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.MANAGE_ORDERS)
                || permissionGuard.hasRestaurantAccess(user, order.getRestaurantId(), StaffPermission.VIEW_REPORTS);
        if (!isCustomer && !isRestaurant && !user.isAdmin()) {
            throw new ForbiddenException("Access denied to invoice");
        }
        if (order.getStatus() == com.foodspot.model.OrderStatus.AWAITING_PAYMENT
                || (order.getPaymentStatus() != com.foodspot.model.PaymentStatus.SUCCESS
                    && order.getPaymentStatus() != com.foodspot.model.PaymentStatus.PARTIALLY_REFUNDED
                    && order.getPaymentStatus() != com.foodspot.model.PaymentStatus.REFUNDED)) {
            throw new com.foodspot.exception.BadRequestException("PAYMENT_REQUIRED",
                    "Official payment bill/invoice is available only after verified online payment confirmation.");
        }

        byte[] pdf = pdfInvoiceGenerator.generateInvoicePdf(order);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"invoice-" + order.getOrderNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/api/restaurant/invoices")
    public ApiResponse<List<Order>> listRestaurantInvoices(@RequestParam String restaurantId) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.VIEW_REPORTS);
        return ApiResponse.ok(orderRepository.findByRestaurantId(restaurantId).stream()
                .filter(o -> o.getStatus() != com.foodspot.model.OrderStatus.AWAITING_PAYMENT
                        && (o.getPaymentStatus() == com.foodspot.model.PaymentStatus.SUCCESS
                            || o.getPaymentStatus() == com.foodspot.model.PaymentStatus.PARTIALLY_REFUNDED
                            || o.getPaymentStatus() == com.foodspot.model.PaymentStatus.REFUNDED))
                .toList());
    }
}
