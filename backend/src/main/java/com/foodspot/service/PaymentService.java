package com.foodspot.service;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.PaymentCreateRequest;
import com.foodspot.dto.PaymentVerifyRequest;
import com.foodspot.dto.RefundRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.PaymentRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.CryptoUtils;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final NotificationService notificationService;
    private final PermissionGuard permissionGuard;
    private final AuditService auditService;
    private final AppProperties properties;

    public PaymentService(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            NotificationService notificationService,
            PermissionGuard permissionGuard,
            AuditService auditService,
            AppProperties properties) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.notificationService = notificationService;
        this.permissionGuard = permissionGuard;
        this.auditService = auditService;
        this.properties = properties;
    }

    public Map<String, Object> createPaymentIntent(AuthenticatedUser user, PaymentCreateRequest req) {
        Order order = orderRepository.findById(req.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (!user.getUid().equals(order.getCustomerUid()) && !user.isAdmin()) {
            throw new ForbiddenException("Cannot initiate payment for another user's order");
        }
        if (order.getPaymentStatus() == PaymentStatus.SUCCESS) {
            throw new BadRequestException("ALREADY_PAID", "This order is already paid");
        }

        Optional<PaymentRecord> existingOpt = paymentRepository.findPaymentByOrderId(order.getId());
        if (existingOpt.isPresent() && existingOpt.get().getStatus() == PaymentStatus.INITIATED) {
            return buildClientResponse(existingOpt.get());
        }

        long now = System.currentTimeMillis();
        PaymentRecord record = existingOpt.orElseGet(PaymentRecord::new);
        if (record.getId() == null) {
            record.setId(IdGenerator.shortId("pay"));
            record.setCreatedAt(now);
        }
        record.setOrderId(order.getId());
        record.setCustomerUid(order.getCustomerUid());
        record.setRestaurantId(order.getRestaurantId());
        // Always recalculate / take authoritative backend order total
        record.setAmount(order.getTotal());
        record.setIdempotencyKey(req.getIdempotencyKey());
        record.setUpdatedAt(now);

        if (order.getPaymentMethod() == PaymentMethod.CASH_ON_DELIVERY
                || order.getPaymentMethod() == PaymentMethod.CASH_AT_RESTAURANT) {
            record.setGateway("CASH");
            record.setStatus(PaymentStatus.PENDING);
            record.setDemoTransaction(false);
        } else if (order.getPaymentMethod() == PaymentMethod.ONLINE_RAZORPAY && properties.isRazorpayConfigured()) {
            record.setGateway("RAZORPAY");
            record.setGatewayOrderId("order_rzp_" + IdGenerator.secureToken(8));
            record.setStatus(PaymentStatus.INITIATED);
            record.setDemoTransaction(false);
        } else {
            if (!properties.isDemoPaymentEnabled()) {
                throw new BadRequestException("GATEWAY_UNCONFIGURED",
                        "Online payment gateway is not configured and demo mode is disabled");
            }
            record.setGateway("DEMO_SANDBOX");
            record.setGatewayOrderId("demo_" + IdGenerator.secureToken(8));
            record.setStatus(PaymentStatus.INITIATED);
            record.setDemoTransaction(true);
        }

        paymentRepository.savePayment(record);
        order.setPaymentStatus(record.getStatus());
        order.setUpdatedAt(now);
        orderRepository.save(order);

        return buildClientResponse(record);
    }

    public PaymentRecord verifyPayment(AuthenticatedUser user, PaymentVerifyRequest req) {
        PaymentRecord record = paymentRepository.findPaymentById(req.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found"));
        Order order = orderRepository.findById(record.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (!user.getUid().equals(order.getCustomerUid()) && !user.isAdmin()) {
            throw new ForbiddenException("Cannot verify payment for another user's order");
        }
        if (record.getStatus() == PaymentStatus.SUCCESS) {
            // Idempotent return
            return record;
        }

        boolean verified = false;
        if ("RAZORPAY".equals(record.getGateway())) {
            if (!properties.isRazorpayConfigured()) {
                throw new BadRequestException("GATEWAY_UNCONFIGURED", "Razorpay secret not configured");
            }
            if (req.getGatewayOrderId() == null || req.getGatewayPaymentId() == null || req.getGatewaySignature() == null) {
                throw new BadRequestException("MISSING_SIGNATURE", "Gateway payment signature fields are required");
            }
            String payload = req.getGatewayOrderId() + "|" + req.getGatewayPaymentId();
            String expectedSig = CryptoUtils.hmacSha256Hex(properties.getRazorpayKeySecret(), payload);
            verified = CryptoUtils.constantTimeEquals(expectedSig, req.getGatewaySignature())
                    && req.getGatewayOrderId().equals(record.getGatewayOrderId());
            record.setGatewayReference(req.getGatewayPaymentId());
        } else if ("DEMO_SANDBOX".equals(record.getGateway())) {
            verified = Boolean.TRUE.equals(req.getDemoSuccess());
            record.setGatewayReference("DEMO-TXN-" + IdGenerator.numericOtp(6));
            record.setDemoTransaction(true);
        }

        long now = System.currentTimeMillis();
        if (verified) {
            record.setStatus(PaymentStatus.SUCCESS);
            order.setPaymentStatus(PaymentStatus.SUCCESS);
            notificationService.notifyUser(order.getCustomerUid(),
                    "Payment Successful (" + (record.isDemoTransaction() ? "Demo Mode" : record.getGateway()) + ")",
                    "Payment of INR " + record.getAmount() + " received for order " + order.getOrderNumber(),
                    "PAYMENT_SUCCESS", order.getId());
        } else {
            record.setStatus(PaymentStatus.FAILED);
            record.setFailureReason("Signature verification failed or payment declined");
            order.setPaymentStatus(PaymentStatus.FAILED);
            notificationService.notifyUser(order.getCustomerUid(),
                    "Payment Failed",
                    "Payment for order " + order.getOrderNumber() + " failed. Please retry.",
                    "PAYMENT_FAILED", order.getId());
        }
        record.setUpdatedAt(now);
        paymentRepository.savePayment(record);
        order.setUpdatedAt(now);
        orderRepository.save(order);
        return record;
    }

    public void processWebhook(String rawBody, String signatureHeader, Map<String, Object> parsedPayload) {
        String webhookSecret = properties.getRazorpayWebhookSecret();
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new BadRequestException("WEBHOOK_UNCONFIGURED", "Webhook secret is not configured");
        }
        String expected = CryptoUtils.hmacSha256Hex(webhookSecret, rawBody);
        if (!CryptoUtils.constantTimeEquals(expected, signatureHeader)) {
            throw new ForbiddenException("Invalid webhook signature");
        }
        Object gatewayOrderIdObj = parsedPayload.get("gatewayOrderId");
        if (gatewayOrderIdObj == null) {
            return;
        }
        Optional<PaymentRecord> recOpt = paymentRepository.findPaymentByGatewayOrderId(gatewayOrderIdObj.toString());
        if (recOpt.isEmpty() || recOpt.get().getStatus() == PaymentStatus.SUCCESS) {
            return; // Idempotent ignore
        }
        PaymentRecord rec = recOpt.get();
        String event = String.valueOf(parsedPayload.getOrDefault("event", ""));
        if ("payment.captured".equalsIgnoreCase(event)) {
            rec.setStatus(PaymentStatus.SUCCESS);
            rec.setGatewayReference(String.valueOf(parsedPayload.getOrDefault("gatewayPaymentId", "")));
            rec.setUpdatedAt(System.currentTimeMillis());
            paymentRepository.savePayment(rec);
            orderRepository.findById(rec.getOrderId()).ifPresent(o -> {
                o.setPaymentStatus(PaymentStatus.SUCCESS);
                o.setUpdatedAt(System.currentTimeMillis());
                orderRepository.save(o);
            });
        }
    }

    public PaymentRecord getPayment(AuthenticatedUser user, String paymentId) {
        PaymentRecord rec = paymentRepository.findPaymentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        boolean isOwner = permissionGuard.hasRestaurantAccess(user, rec.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!user.getUid().equals(rec.getCustomerUid()) && !isOwner && !user.isAdmin()) {
            throw new ForbiddenException("Access denied to payment record");
        }
        return rec;
    }

    public List<PaymentRecord> listCustomerPayments(String uid) {
        return paymentRepository.findPaymentsByCustomerUid(uid);
    }

    public RefundRecord initiateRefund(AuthenticatedUser user, RefundRequest req) {
        PaymentRecord payment = paymentRepository.findPaymentById(req.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        boolean isOwner = permissionGuard.hasRestaurantAccess(user, payment.getRestaurantId(), StaffPermission.MANAGE_ORDERS);
        if (!isOwner && !user.isAdmin()) {
            throw new ForbiddenException("Only authorized restaurant owners or platform admins can issue refunds");
        }
        if (payment.getStatus() != PaymentStatus.SUCCESS && payment.getStatus() != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new BadRequestException("REFUND_INELIGIBLE", "Only successful payments can be refunded");
        }

        double alreadyRefunded = paymentRepository.findRefundsByOrderId(payment.getOrderId()).stream()
                .mapToDouble(RefundRecord::getAmount)
                .sum();
        double requested = MoneyUtils.round(req.getAmount());
        if (alreadyRefunded + requested > payment.getAmount()) {
            throw new BadRequestException("REFUND_EXCEEDS_PAID", "Refund exceeds remaining paid amount");
        }

        long now = System.currentTimeMillis();
        RefundRecord refund = new RefundRecord();
        refund.setId(IdGenerator.shortId("ref"));
        refund.setPaymentId(payment.getId());
        refund.setOrderId(payment.getOrderId());
        refund.setRestaurantId(payment.getRestaurantId());
        refund.setAmount(requested);
        refund.setReason(req.getReason().trim());
        refund.setStatus("REFUNDED");
        refund.setGatewayRefundReference((payment.isDemoTransaction() ? "DEMO-REF-" : "REF-") + IdGenerator.numericOtp(6));
        refund.setInitiatedBy(user.getUid());
        refund.setCreatedAt(now);
        paymentRepository.saveRefund(refund);

        boolean fullRefund = Math.abs((alreadyRefunded + requested) - payment.getAmount()) < 0.01;
        PaymentStatus newStatus = fullRefund ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED;
        payment.setStatus(newStatus);
        payment.setUpdatedAt(now);
        paymentRepository.savePayment(payment);

        orderRepository.findById(payment.getOrderId()).ifPresent(o -> {
            o.setPaymentStatus(newStatus);
            o.setUpdatedAt(now);
            orderRepository.save(o);
        });

        notificationService.notifyUser(payment.getCustomerUid(), "Refund Processed",
                "Refund of INR " + requested + " initiated for your order.", "REFUND_UPDATE", payment.getOrderId());
        auditService.record(user.getUid(), user.getEmail(), "REFUND_ISSUED", "PAYMENT", payment.getId(),
                Map.of("amount", requested, "reason", req.getReason()));
        return refund;
    }

    private Map<String, Object> buildClientResponse(PaymentRecord record) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("payment", record);
        map.put("demoMode", record.isDemoTransaction());
        if ("RAZORPAY".equals(record.getGateway())) {
            // Expose ONLY public keyId, NEVER keySecret!
            map.put("razorpayKeyId", properties.getRazorpayKeyId());
        }
        return map;
    }
}
