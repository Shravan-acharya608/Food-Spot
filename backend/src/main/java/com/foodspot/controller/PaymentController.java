package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.PaymentCreateRequest;
import com.foodspot.dto.PaymentVerifyRequest;
import com.foodspot.dto.RefundRequest;
import com.foodspot.model.PaymentRecord;
import com.foodspot.model.RefundRecord;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.PaymentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class PaymentController {

    private final PaymentService paymentService;
    private final PermissionGuard permissionGuard;
    private final ObjectMapper objectMapper;

    public PaymentController(
            PaymentService paymentService,
            PermissionGuard permissionGuard,
            ObjectMapper objectMapper) {
        this.paymentService = paymentService;
        this.permissionGuard = permissionGuard;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/api/payments/create")
    public ApiResponse<Map<String, Object>> createPayment(@Valid @RequestBody PaymentCreateRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Payment initiated", paymentService.createPaymentIntent(user, req));
    }

    @PostMapping("/api/payments/verify")
    public ApiResponse<PaymentRecord> verifyPayment(@Valid @RequestBody PaymentVerifyRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Payment verified", paymentService.verifyPayment(user, req));
    }

    @PostMapping("/api/payments/webhook")
    @SuppressWarnings("unchecked")
    public ApiResponse<Void> handleWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) throws Exception {
        Map<String, Object> parsed = objectMapper.readValue(rawBody, Map.class);
        paymentService.processWebhook(rawBody, signature, parsed);
        return ApiResponse.ok("Webhook processed", null);
    }

    @GetMapping("/api/payments/{paymentId}")
    public ApiResponse<PaymentRecord> getPayment(@PathVariable String paymentId) {
        return ApiResponse.ok(paymentService.getPayment(permissionGuard.currentUser(), paymentId));
    }

    @GetMapping("/api/me/payments")
    public ApiResponse<List<PaymentRecord>> myPayments() {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok(paymentService.listCustomerPayments(user.getUid()));
    }

    @GetMapping("/api/restaurant/payments")
    public ApiResponse<List<PaymentRecord>> restaurantPayments(@RequestParam String restaurantId) {
        return ApiResponse.ok(paymentService.listRestaurantPayments(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/refunds")
    public ApiResponse<RefundRecord> initiateRefund(@Valid @RequestBody RefundRequest req) {
        return ApiResponse.ok("Refund processed", paymentService.initiateRefund(permissionGuard.currentUser(), req));
    }
}
